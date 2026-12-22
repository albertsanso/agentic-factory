package dev.asf.agentexecution.persistence.contextpack;

import dev.asf.agentexecution.core.RecordedContextPack;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ContextPack;
import dev.asf.agentexecution.core.domain.model.ContextPart;
import dev.asf.agentexecution.core.domain.port.ContextPackRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class ContextPackRepositoryJdbc implements ContextPackRepository {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    ContextPackRepositoryJdbc(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public void add(ContextPack pack) {
        jdbc.sql("""
                insert into agent_execution.context_pack
                    (run_id, attempt, base_commit, estimated_tokens, parts, reason)
                values (?, ?, ?, ?, ?, ?)
                on conflict (run_id, attempt) do nothing
                """)
                .params(
                        pack.runId().value(),
                        pack.attempt(),
                        pack.commit(),
                        pack.estimatedTokens(),
                        json.writeValueAsString(pack.parts()),
                        pack.reason())
                .update();
    }

    @Override
    public List<RecordedContextPack> ofWorkItem(WorkItemId workItemId) {
        return jdbc.sql("""
                select p.run_id, p.attempt, p.base_commit, p.estimated_tokens, p.parts, p.reason, p.recorded_at,
                       r.stage, r.agent_role, r.agent_version
                from agent_execution.context_pack p
                join agent_execution.run r on r.id = p.run_id
                where r.work_item_id = ?
                order by r.requested_at, p.run_id, p.attempt
                """)
                .param(workItemId.value())
                .query((row, _) -> recorded(row))
                .list();
    }

    private RecordedContextPack recorded(ResultSet row) throws SQLException {
        return new RecordedContextPack(
                row.getString("stage"),
                row.getString("agent_role"),
                AgentVersionNumber.parse(row.getString("agent_version")),
                row.getObject("recorded_at", OffsetDateTime.class).toInstant(),
                new ContextPack(
                        new RunId(row.getObject("run_id", UUID.class)),
                        row.getInt("attempt"),
                        row.getString("base_commit"),
                        row.getInt("estimated_tokens"),
                        List.of(json.readValue(row.getString("parts"), ContextPart[].class)),
                        row.getString("reason")));
    }
}
