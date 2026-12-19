package dev.asf.agentexecution.persistence.modelcall;

import dev.asf.agentexecution.core.Transcript;
import dev.asf.agentexecution.core.domain.port.TranscriptRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Reads and deletes the content of model calls, and keeps the time at which work items ended. Plain JDBC. */
@Repository
public class TranscriptRepositoryJdbc implements TranscriptRepository {

    private final JdbcTemplate jdbc;

    TranscriptRepositoryJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private record Row(int attempt, Transcript.Entry entry) {}

    @Override
    @Transactional(readOnly = true)
    public Transcript transcript(RunId runId, Instant cutoff) {
        var rows = jdbc.query(
                """
                select c.attempt, c.call_id, c.answered_at, c.first_turn, c.omitted, c.sha256, c.content
                from agent_execution.model_call_content c
                left join agent_execution.ended_work_item e on e.work_item_id = c.work_item_id
                where c.run_id = ? and (e.ended_at is null or e.ended_at > ?)
                order by c.attempt, c.first_turn, c.answered_at, c.call_id""",
                (rs, _) -> {
                    var omitted = rs.getString("omitted");
                    var bytes = rs.getBytes("content");
                    return new Row(
                            rs.getInt("attempt"),
                            new Transcript.Entry(
                                    rs.getObject("call_id", UUID.class),
                                    rs.getTimestamp("answered_at").toInstant(),
                                    rs.getInt("first_turn"),
                                    omitted,
                                    rs.getString("sha256"),
                                    omitted == null ? new String(bytes, StandardCharsets.UTF_8) : null));
                },
                runId.value(),
                Timestamp.from(cutoff));
        var attempts = new ArrayList<Transcript.AttemptTranscript>();
        List<Transcript.Entry> current = null;
        int attempt = -1;
        for (var row : rows) {
            if (current == null || row.attempt() != attempt) {
                attempt = row.attempt();
                current = new ArrayList<>();
                attempts.add(new Transcript.AttemptTranscript(attempt, current));
            }
            current.add(row.entry());
        }
        return new Transcript(runId, List.copyOf(attempts));
    }

    @Override
    @Transactional
    public void markEnded(WorkItemId workItemId, Instant endedAt) {
        jdbc.update(
                "insert into agent_execution.ended_work_item (work_item_id, ended_at) values (?, ?)"
                        + " on conflict (work_item_id) do nothing",
                workItemId.value(),
                Timestamp.from(endedAt));
    }

    @Override
    @Transactional
    public int deleteEndedUntil(Instant cutoff, int limit) {
        return jdbc.update(
                """
                delete from agent_execution.model_call_content
                where call_id in (
                    select c.call_id from agent_execution.model_call_content c
                    join agent_execution.ended_work_item e on e.work_item_id = c.work_item_id
                    where e.ended_at <= ?
                    limit ?)""",
                Timestamp.from(cutoff),
                limit);
    }
}
