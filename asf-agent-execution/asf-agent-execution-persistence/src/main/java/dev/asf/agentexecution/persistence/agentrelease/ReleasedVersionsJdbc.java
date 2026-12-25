package dev.asf.agentexecution.persistence.agentrelease;

import dev.asf.agentexecution.api.AgentVersionReleased;
import dev.asf.agentexecution.core.domain.event.AgentVersionReleasedEvent;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/** The releases, in the table {@code agent_release}. Plain JDBC: rows are only inserted. */
@Repository
public class ReleasedVersionsJdbc implements ReleasedVersions {

    private static final String COLUMNS = "role, sequence, version, released_by, released_at, reason, evaluated";

    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final AgentCanaries canaries;

    ReleasedVersionsJdbc(JdbcClient jdbc, Outbox outbox, AgentCanaries canaries) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.canaries = canaries;
    }

    @Override
    public Optional<AgentRelease> latest(String role) {
        return jdbc.sql("select " + COLUMNS
                        + " from agent_execution.agent_release where role = ? order by sequence desc limit 1")
                .param(role)
                .query((row, _) -> release(row))
                .optional();
    }

    @Override
    public List<AgentRelease> history(String role) {
        return jdbc.sql("select " + COLUMNS
                        + " from agent_execution.agent_release where role = ? order by sequence")
                .param(role)
                .query((row, _) -> release(row))
                .list();
    }

    @Override
    @Transactional
    public boolean add(AgentRelease release) {
        var added = jdbc.sql("insert into agent_execution.agent_release (" + COLUMNS
                        + ") values (?, ?, ?, ?, ?, ?, ?) on conflict (role, sequence) do nothing")
                .params(
                        release.role(),
                        release.sequence(),
                        release.version().toString(),
                        release.releasedBy(),
                        Timestamp.from(release.releasedAt()),
                        release.reason(),
                        release.evaluated())
                .update();
        if (added == 0) {
            return false;
        }
        for (var event : release.getEvents()) {
            if (!(event instanceof AgentVersionReleasedEvent released)) {
                throw new IllegalStateException("No published form of " + event.getClass());
            }
            outbox.append(new AgentVersionReleased(
                    released.role(), released.version(), released.actor(), released.evaluated()));
        }
        return true;
    }

    @Override
    @Transactional
    public boolean add(AgentRelease release, AgentCanary canary) {
        if (!canaries.end(canary)) {
            return false;
        }
        if (!add(release)) {
            // Another release came first: the canary goes on.
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return false;
        }
        return true;
    }

    private static AgentRelease release(ResultSet row) throws SQLException {
        return AgentRelease.createExisting(
                row.getString("role"),
                row.getInt("sequence"),
                AgentVersionNumber.parse(row.getString("version")),
                row.getString("released_by"),
                row.getTimestamp("released_at").toInstant(),
                row.getString("reason"),
                row.getBoolean("evaluated"));
    }
}
