package dev.asf.agentexecution.persistence.externaltool;

import dev.asf.agentexecution.api.ExternalToolApproved;
import dev.asf.agentexecution.api.ExternalToolWithdrawn;
import dev.asf.agentexecution.api.ExternalToolWithheld;
import dev.asf.agentexecution.core.domain.event.ExternalToolApprovedEvent;
import dev.asf.agentexecution.core.domain.event.ExternalToolWithdrawnEvent;
import dev.asf.agentexecution.core.domain.event.ExternalToolWithheldEvent;
import dev.asf.agentexecution.core.domain.model.ExternalTool;
import dev.asf.agentexecution.core.domain.model.ToolApproval;
import dev.asf.agentexecution.core.domain.model.ToolDefinitionContent;
import dev.asf.agentexecution.core.domain.model.ToolServerContact;
import dev.asf.agentexecution.core.domain.model.ToolWithdrawal;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** External tools in the tables {@code external_tool}, {@code external_tool_definition} and {@code tool_server}. */
@Repository
public class ExternalToolsJdbc implements ExternalTools {

    private static final String SELECT = """
            select server, name, seen_digest, seen_at, approved_digest, approved_by, approved_at, approval_reason,
                   withdrawn_by, withdrawn_at, withdrawal_reason
            from agent_execution.external_tool
            """;

    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final JsonMapper json = JsonMapper.builder().build();

    ExternalToolsJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    /** An advisory lock, as there may be no row yet. */
    @Override
    @Transactional
    public <T> T inTool(String server, String name, Supplier<T> action) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(?, 0))")
                .param("external-tool:" + server + "__" + name)
                .query((_, _) -> true)
                .single();
        return action.get();
    }

    @Override
    public Optional<ExternalTool> find(String server, String name) {
        return jdbc.sql(SELECT + "where server = ? and name = ?")
                .params(server, name)
                .query((row, _) -> tool(row))
                .optional();
    }

    @Override
    public List<ExternalTool> all() {
        return jdbc.sql(SELECT + "order by server, name").query((row, _) -> tool(row)).list();
    }

    @Override
    @Transactional
    public void save(ExternalTool tool) {
        var approval = tool.approval();
        var withdrawal = tool.withdrawal();
        jdbc.sql("""
                        insert into agent_execution.external_tool
                            (server, name, seen_digest, seen_at, approved_digest, approved_by, approved_at,
                             approval_reason, withdrawn_by, withdrawn_at, withdrawal_reason)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (server, name) do update set
                            seen_digest = excluded.seen_digest, seen_at = excluded.seen_at,
                            approved_digest = excluded.approved_digest, approved_by = excluded.approved_by,
                            approved_at = excluded.approved_at, approval_reason = excluded.approval_reason,
                            withdrawn_by = excluded.withdrawn_by, withdrawn_at = excluded.withdrawn_at,
                            withdrawal_reason = excluded.withdrawal_reason""")
                .params(
                        tool.server(),
                        tool.name(),
                        tool.seenDigest(),
                        Timestamp.from(tool.seenAt()),
                        approval == null ? null : approval.digest(),
                        approval == null ? null : approval.by(),
                        approval == null ? null : Timestamp.from(approval.at()),
                        approval == null ? null : approval.reason(),
                        withdrawal == null ? null : withdrawal.by(),
                        withdrawal == null ? null : Timestamp.from(withdrawal.at()),
                        withdrawal == null ? null : withdrawal.reason())
                .update();
        for (var event : tool.getEvents()) {
            outbox.append(published(event));
        }
    }

    @Override
    @Transactional
    public void addDefinition(ToolDefinitionContent definition) {
        var content = definition.content();
        jdbc.sql("""
                        insert into agent_execution.external_tool_definition (digest, content) values (?, ?)
                        on conflict (digest) do nothing""")
                .params(definition.digest(), content)
                .update();
        var stored = content(definition.digest()).orElseThrow();
        if (!Arrays.equals(stored, content)) {
            throw new IllegalStateException(
                    "The definition " + definition.digest() + " is stored with other content");
        }
    }

    @Override
    public Optional<ToolDefinitionContent> definition(String digest) {
        return content(digest).map(content -> {
            var fields = json.readValue(
                    new String(content, StandardCharsets.UTF_8), new TypeReference<Map<String, Object>>() {});
            @SuppressWarnings("unchecked")
            var schema = (Map<String, Object>) fields.get("inputSchema");
            return new ToolDefinitionContent(
                    digest,
                    (String) fields.get("name"),
                    (String) fields.get("description"),
                    schema,
                    (Boolean) fields.get("readOnlyHint"));
        });
    }

    private Optional<byte[]> content(String digest) {
        return jdbc.sql("select content from agent_execution.external_tool_definition where digest = ?")
                .param(digest)
                .query((row, _) -> row.getBytes(1))
                .optional();
    }

    @Override
    public List<ToolServerContact> contacts() {
        return jdbc.sql("select name, last_contact, problem from agent_execution.tool_server order by name")
                .query((row, _) -> new ToolServerContact(
                        row.getString("name"), instant(row, "last_contact"), row.getString("problem")))
                .list();
    }

    @Override
    public void reached(String server, Instant at) {
        jdbc.sql("""
                        insert into agent_execution.tool_server (name, last_contact, problem) values (?, ?, null)
                        on conflict (name) do update set last_contact = excluded.last_contact, problem = null""")
                .params(server, Timestamp.from(at))
                .update();
    }

    @Override
    public void failed(String server, String problem) {
        jdbc.sql("""
                        insert into agent_execution.tool_server (name, problem) values (?, ?)
                        on conflict (name) do update set problem = excluded.problem""")
                .params(server, problem)
                .update();
    }

    private static ExternalTool tool(ResultSet row) throws SQLException {
        var approved = row.getString("approved_digest");
        var withdrawnBy = row.getString("withdrawn_by");
        return ExternalTool.createExisting(
                row.getString("server"),
                row.getString("name"),
                row.getString("seen_digest"),
                instant(row, "seen_at"),
                approved == null
                        ? null
                        : new ToolApproval(
                                approved, row.getString("approved_by"), instant(row, "approved_at"),
                                row.getString("approval_reason")),
                withdrawnBy == null
                        ? null
                        : new ToolWithdrawal(
                                withdrawnBy, instant(row, "withdrawn_at"), row.getString("withdrawal_reason")));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static DomainEvent published(Event event) {
        return switch (event) {
            case ExternalToolWithheldEvent e -> new ExternalToolWithheld(e.tool(), e.approvedDigest(), e.seenDigest());
            case ExternalToolApprovedEvent e -> new ExternalToolApproved(e.tool(), e.digest(), e.actor());
            case ExternalToolWithdrawnEvent e -> new ExternalToolWithdrawn(e.tool(), e.digest(), e.actor());
            default -> throw new IllegalStateException("Unknown event " + event.getClass().getName());
        };
    }
}
