package dev.asf.agentexecution.persistence.runtrace;

import dev.asf.agentexecution.core.domain.model.ContentDigest;
import dev.asf.agentexecution.core.domain.model.ContextPack;
import dev.asf.agentexecution.core.domain.model.ContextPart;
import dev.asf.agentexecution.core.domain.model.EgressRequest;
import dev.asf.agentexecution.core.domain.model.ModelUsage;
import dev.asf.agentexecution.core.domain.model.RunRecords;
import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.agentexecution.core.domain.model.ToolCallDecision;
import dev.asf.agentexecution.core.domain.model.ToolCallOutcome;
import dev.asf.agentexecution.core.domain.port.RunTraceReader;
import dev.asf.platform.kernel.RunId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Reads what is stored about one run, one query for each source and each by an index. It never reads content. */
@Repository
public class RunTraceReaderJdbc implements RunTraceReader {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    RunTraceReaderJdbc(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    private record Usage(UUID callId, Integer attempt, Instant answeredAt, boolean shortened, ModelUsage usage) {}

    @Override
    @Transactional(readOnly = true)
    public RunRecords read(RunId runId) {
        var id = runId.value();
        var requestedAt = jdbc.sql("select requested_at from agent_execution.run where id = ?")
                .param(id)
                .query((row, _) -> instant(row, "requested_at"))
                .single();
        var attempts = jdbc.sql(
                        "select attempt, claimed_at, ended_at from agent_execution.run_attempt where run_id = ?"
                                + " order by attempt")
                .param(id)
                .query((row, _) -> new RunRecords.Attempt(
                        row.getInt("attempt"), instant(row, "claimed_at"), instant(row, "ended_at")))
                .list();
        return new RunRecords(
                requestedAt, attempts, modelCalls(id), toolCalls(runId), requests(runId), contextPacks(runId));
    }

    private List<RunRecords.Call> modelCalls(UUID runId) {
        var rows = jdbc.sql("""
                select c.id, c.attempt, c.answered_at, c.shortened, u.model, u.input_tokens, u.cache_write_5m_tokens,
                       u.cache_write_1h_tokens, u.cache_read_tokens, u.output_tokens, u.cost_usd
                from agent_execution.model_call c
                join agent_execution.model_usage u on u.call_id = c.id
                where c.run_id = ?
                order by c.answered_at, c.id, u.position""")
                .param(runId)
                .query((row, _) -> new Usage(
                        row.getObject("id", UUID.class),
                        row.getObject("attempt", Integer.class),
                        instant(row, "answered_at"),
                        row.getBoolean("shortened"),
                        new ModelUsage(
                                row.getString("model"),
                                row.getLong("input_tokens"),
                                row.getLong("cache_write_5m_tokens"),
                                row.getLong("cache_write_1h_tokens"),
                                row.getLong("cache_read_tokens"),
                                row.getLong("output_tokens"),
                                row.getBigDecimal("cost_usd"))))
                .list();
        var calls = new LinkedHashMap<UUID, List<Usage>>();
        rows.forEach(row -> calls.computeIfAbsent(row.callId(), _ -> new ArrayList<>()).add(row));
        return calls.values().stream()
                .map(usages -> {
                    var first = usages.getFirst();
                    return new RunRecords.Call(
                            first.callId(),
                            first.attempt(),
                            first.answeredAt(),
                            usages.stream().map(Usage::usage).toList(),
                            first.shortened());
                })
                .toList();
    }

    private List<ToolCall> toolCalls(RunId runId) {
        return jdbc.sql("""
                select id, attempt, call_id, tool, admitted_at, decision, reason, arguments_size, arguments_sha256,
                       outcome, duration_ms, result_size, result_sha256
                from agent_execution.tool_call where run_id = ?
                order by attempt, admitted_at""")
                .param(runId.value())
                .query((row, _) -> {
                    var outcome = row.getString("outcome");
                    var duration = row.getObject("duration_ms", Long.class);
                    var size = row.getObject("result_size", Long.class);
                    return ToolCall.createExisting(
                            row.getObject("id", UUID.class),
                            runId,
                            row.getInt("attempt"),
                            row.getString("call_id"),
                            row.getString("tool"),
                            instant(row, "admitted_at"),
                            ToolCallDecision.valueOf(row.getString("decision")),
                            row.getString("reason"),
                            new ContentDigest(row.getLong("arguments_size"), row.getString("arguments_sha256")),
                            outcome == null ? null : ToolCallOutcome.valueOf(outcome),
                            duration == null ? null : Duration.ofMillis(duration),
                            size == null ? null : new ContentDigest(size, row.getString("result_sha256")));
                })
                .list();
    }

    private List<EgressRequest> requests(RunId runId) {
        return jdbc.sql("""
                select attempt, sequence, tool_call_id, requested_at, host, port, decision, reason
                from agent_execution.egress_request where run_id = ?
                order by attempt, sequence""")
                .param(runId.value())
                .query((row, _) -> new EgressRequest(
                        runId,
                        row.getInt("attempt"),
                        row.getLong("sequence"),
                        row.getObject("tool_call_id", UUID.class),
                        instant(row, "requested_at"),
                        row.getString("host"),
                        row.getInt("port"),
                        row.getString("decision"),
                        row.getString("reason")))
                .list();
    }

    private List<RunRecords.Context> contextPacks(RunId runId) {
        return jdbc.sql("""
                select attempt, base_commit, estimated_tokens, parts, reason, recorded_at
                from agent_execution.context_pack where run_id = ?
                order by attempt""")
                .param(runId.value())
                .query((row, _) -> new RunRecords.Context(
                        new ContextPack(
                                runId,
                                row.getInt("attempt"),
                                row.getString("base_commit"),
                                row.getInt("estimated_tokens"),
                                List.of(json.readValue(row.getString("parts"), ContextPart[].class)),
                                row.getString("reason")),
                        instant(row, "recorded_at")))
                .list();
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
