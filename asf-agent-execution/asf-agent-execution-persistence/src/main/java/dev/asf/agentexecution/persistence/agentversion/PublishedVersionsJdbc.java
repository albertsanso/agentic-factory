package dev.asf.agentexecution.persistence.agentversion;

import dev.asf.agentexecution.api.AgentVersionApproved;
import dev.asf.agentexecution.api.AgentVersionDeclined;
import dev.asf.agentexecution.api.AgentVersionPublished;
import dev.asf.agentexecution.core.domain.event.AgentVersionApprovedEvent;
import dev.asf.agentexecution.core.domain.event.AgentVersionDeclinedEvent;
import dev.asf.agentexecution.core.domain.event.AgentVersionPublishedEvent;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The versions with where they came from, in the table {@code agent_version}. Plain JDBC, as a taken number and a second
 * decision are answers here and no errors. A row is inserted, and updated once at most, when a person decides.
 */
@Repository
public class PublishedVersionsJdbc implements PublishedVersions {

    private static final String SELECT = """
            select role, version, model, effort, prompt, settings, content_hash, changes, context_tokens, published_at,
                   base_version, published_by, publish_reason, approval, decided_by, decided_at, decline_reason
            from agent_execution.agent_version
            """;

    /** As numbers, so that 1.10.0 comes after 1.9.0. */
    private static final Comparator<PublishedVersion> ORDER = Comparator
            .comparing((PublishedVersion published) -> published.version().role())
            .thenComparing(published -> published.version().number());

    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final JsonMapper json;

    PublishedVersionsJdbc(JdbcClient jdbc, Outbox outbox, JsonMapper json) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.json = json;
    }

    @Override
    public Optional<PublishedVersion> find(String role, AgentVersionNumber number) {
        return jdbc.sql(SELECT + "where role = ? and version = ?")
                .params(role, number.toString())
                .query((row, _) -> published(row))
                .optional();
    }

    @Override
    public List<PublishedVersion> ofRole(String role) {
        return jdbc.sql(SELECT + "where role = ?").param(role).query((row, _) -> published(row)).list().stream()
                .sorted(ORDER)
                .toList();
    }

    @Override
    public List<PublishedVersion> all() {
        return jdbc.sql(SELECT).query((row, _) -> published(row)).list().stream().sorted(ORDER).toList();
    }

    @Override
    @Transactional
    public boolean add(PublishedVersion published) {
        var version = published.version();
        var added = jdbc.sql("""
                        insert into agent_execution.agent_version
                            (role, version, model, effort, prompt, settings, content_hash, changes, context_tokens,
                             published_at, base_version, published_by, publish_reason, approval)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (role, version) do nothing""")
                .params(
                        version.role(),
                        version.number().toString(),
                        version.model(),
                        version.effort(),
                        version.prompt(),
                        json.writeValueAsString(new AgentSettings(
                                version.tools(), version.callLimit(), version.rules(), version.produces())),
                        version.contentHash(),
                        version.changes().name(),
                        version.contextTokens(),
                        Timestamp.from(published.publishedAt()),
                        published.base().toString(),
                        published.publishedBy(),
                        published.publishReason(),
                        published.approval().name())
                .update();
        return publishedIf(added, published);
    }

    @Override
    @Transactional
    public boolean decide(PublishedVersion published) {
        var decided = jdbc.sql("""
                        update agent_execution.agent_version
                        set approval = ?, decided_by = ?, decided_at = ?, decline_reason = ?
                        where role = ? and version = ? and approval = 'WAITING'""")
                .params(
                        published.approval().name(),
                        published.decidedBy(),
                        Timestamp.from(published.decidedAt()),
                        published.declineReason(),
                        published.version().role(),
                        published.version().number().toString())
                .update();
        return publishedIf(decided, published);
    }

    private boolean publishedIf(int stored, PublishedVersion version) {
        if (stored == 0) {
            return false;
        }
        for (var event : version.getEvents()) {
            outbox.append(published(event));
        }
        return true;
    }

    private static DomainEvent published(org.albertsanso.commons.event.Event event) {
        return switch (event) {
            case AgentVersionPublishedEvent e -> new AgentVersionPublished(
                    e.role(), e.version(), e.base(), e.changedSettings(), e.waiting(), e.actor());
            case AgentVersionApprovedEvent e -> new AgentVersionApproved(e.role(), e.version(), e.actor());
            case AgentVersionDeclinedEvent e -> new AgentVersionDeclined(e.role(), e.version(), e.actor());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }

    private PublishedVersion published(ResultSet row) throws SQLException {
        var settings = json.readValue(row.getString("settings"), AgentSettings.class);
        var base = row.getString("base_version");
        var decidedAt = row.getTimestamp("decided_at");
        return PublishedVersion.createExisting(
                new AgentVersion(
                        row.getString("role"),
                        AgentVersionNumber.parse(row.getString("version")),
                        row.getString("model"),
                        row.getString("effort"),
                        row.getString("prompt"),
                        settings.tools(),
                        settings.callLimit(),
                        settings.rules(),
                        row.getString("content_hash"),
                        settings.produces(),
                        ChangePolicy.valueOf(row.getString("changes")),
                        row.getInt("context_tokens")),
                base == null ? null : AgentVersionNumber.parse(base),
                row.getString("published_by"),
                row.getTimestamp("published_at").toInstant(),
                row.getString("publish_reason"),
                VersionApproval.valueOf(row.getString("approval")),
                row.getString("decided_by"),
                decidedAt == null ? null : decidedAt.toInstant(),
                row.getString("decline_reason"));
    }
}
