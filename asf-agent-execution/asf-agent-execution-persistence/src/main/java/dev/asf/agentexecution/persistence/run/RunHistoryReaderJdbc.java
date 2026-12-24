package dev.asf.agentexecution.persistence.run;

import dev.asf.agentexecution.core.RunHistoryReport;
import dev.asf.agentexecution.core.domain.port.RunHistoryReader;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Reads runs, model calls and tool calls for audit. Plain JDBC, read only, and never any content. */
@Repository
public class RunHistoryReaderJdbc implements RunHistoryReader {

    private final JdbcClient jdbc;

    RunHistoryReaderJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RunHistoryReport.Run> runsOf(WorkItemId workItemId) {
        var runs = jdbc.sql("""
                        select id, stage, agent_role, agent_version, status, attempt, requested_at, task,
                               start_merge is not null as resolves_conflict
                        from agent_execution.run where work_item_id = ? order by requested_at, id""")
                .param(workItemId.value())
                .query((rs, _) -> new Header(
                        rs.getObject("id", UUID.class),
                        rs.getString("stage"),
                        rs.getString("agent_role"),
                        rs.getString("agent_version"),
                        rs.getString("status"),
                        rs.getInt("attempt"),
                        rs.getTimestamp("requested_at").toInstant(),
                        rs.getString("task"),
                        rs.getBoolean("resolves_conflict")))
                .list();
        var result = new ArrayList<RunHistoryReport.Run>();
        for (var run : runs) {
            result.add(new RunHistoryReport.Run(
                    new RunId(run.id()),
                    run.stage(),
                    run.agentRole(),
                    run.agentVersion(),
                    run.status(),
                    run.attempts(),
                    run.requestedAt(),
                    modelCalls(run.id()),
                    toolCalls(run.id()),
                    List.of(),
                    run.task(),
                    run.resolvesConflict()));
        }
        return result;
    }

    private List<RunHistoryReport.ModelCall> modelCalls(UUID runId) {
        var models = new LinkedHashMap<UUID, List<String>>();
        var answered = new LinkedHashMap<UUID, java.time.Instant>();
        var stored = new LinkedHashMap<UUID, Boolean>();
        jdbc.sql("""
                        select c.id, c.answered_at, u.model,
                               exists (select 1 from agent_execution.model_call_content k
                                       where k.call_id = c.id and k.omitted is null) as content_stored
                        from agent_execution.model_call c
                        left join agent_execution.model_usage u on u.call_id = c.id
                        where c.run_id = ? order by c.answered_at, c.id, u.position""")
                .param(runId)
                .query((rs, _) -> {
                    var id = rs.getObject("id", UUID.class);
                    answered.putIfAbsent(id, rs.getTimestamp("answered_at").toInstant());
                    stored.putIfAbsent(id, rs.getBoolean("content_stored"));
                    models.computeIfAbsent(id, _ -> new ArrayList<>());
                    var model = rs.getString("model");
                    if (model != null) {
                        models.get(id).add(model);
                    }
                    return id;
                })
                .list();
        var calls = new ArrayList<RunHistoryReport.ModelCall>();
        for (Map.Entry<UUID, List<String>> call : models.entrySet()) {
            calls.add(new RunHistoryReport.ModelCall(
                    call.getKey(), answered.get(call.getKey()), call.getValue(), stored.get(call.getKey())));
        }
        return calls;
    }

    private List<RunHistoryReport.ToolCall> toolCalls(UUID runId) {
        return jdbc.sql("""
                        select attempt, tool, admitted_at, decision, reason, outcome, arguments_sha256, result_sha256
                        from agent_execution.tool_call where run_id = ? order by admitted_at, id""")
                .param(runId)
                .query((rs, _) -> new RunHistoryReport.ToolCall(
                        rs.getInt("attempt"),
                        rs.getString("tool"),
                        rs.getTimestamp("admitted_at").toInstant(),
                        rs.getString("decision"),
                        rs.getString("reason"),
                        rs.getString("outcome"),
                        rs.getString("arguments_sha256"),
                        rs.getString("result_sha256")))
                .list();
    }

    private record Header(
            UUID id,
            String stage,
            String agentRole,
            String agentVersion,
            String status,
            int attempts,
            java.time.Instant requestedAt,
            String task,
            boolean resolvesConflict) {}
}
