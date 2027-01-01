package dev.asf.operations.persistence.deploymentcheck;

import dev.asf.operations.api.DeploymentRegressed;
import dev.asf.operations.core.domain.event.DeploymentRegressedEvent;
import dev.asf.operations.core.domain.model.CheckState;
import dev.asf.operations.core.domain.model.DeploymentCheck;
import dev.asf.operations.core.domain.model.SignalResult;
import dev.asf.operations.core.domain.port.DeploymentCheckRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class DeploymentCheckRepositoryJdbc implements DeploymentCheckRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcClient jdbc;
    private final Outbox outbox;

    DeploymentCheckRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public boolean add(DeploymentCheck check) {
        return jdbc.sql("""
                        insert into operations.deployment_check
                            (id, repository, commit_sha, deployed_at, state, signals)
                        values (?, ?, ?, ?, ?, cast(? as jsonb))
                        on conflict do nothing""")
                        .params(
                                check.id(), check.repository(), check.commit(), Timestamp.from(check.deployedAt()),
                                check.state().name(), JSON.writeValueAsString(check.signals()))
                        .update()
                > 0;
    }

    @Override
    @Transactional
    public boolean decide(DeploymentCheck check) {
        var decided = jdbc.sql("""
                        update operations.deployment_check
                        set state = ?, signals = cast(? as jsonb), reason = ?, decided_at = ?
                        where id = ? and state = 'PENDING'""")
                .params(
                        check.state().name(), JSON.writeValueAsString(check.signals()), check.reason(),
                        Timestamp.from(check.decidedAt()), check.id())
                .update();
        if (decided > 0) {
            check.getEvents().stream().map(DeploymentCheckRepositoryJdbc::published).forEach(outbox::append);
        }
        return decided > 0;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DeploymentCheck> find(UUID id) {
        return jdbc.sql("select * from operations.deployment_check where id = ?")
                .param(id)
                .query((row, _) -> check(row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> pending() {
        return jdbc.sql("select id from operations.deployment_check where state = 'PENDING' order by deployed_at")
                .query(UUID.class)
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean deployedBetween(String repository, Instant after, Instant until) {
        return jdbc.sql("""
                        select exists(select 1 from operations.deployment_check
                            where repository = ? and deployed_at > ? and deployed_at <= ?)""")
                .params(repository, Timestamp.from(after), Timestamp.from(until))
                .query(Boolean.class)
                .single();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeploymentCheck> latest(Collection<String> repositories, int limit) {
        if (repositories.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        select * from operations.deployment_check where repository in (:repositories)
                        order by deployed_at desc limit :limit""")
                .param("repositories", repositories)
                .param("limit", limit)
                .query((row, _) -> check(row))
                .list();
    }

    private static DeploymentCheck check(ResultSet row) throws SQLException {
        var decided = row.getTimestamp("decided_at");
        return DeploymentCheck.createExisting(
                row.getObject("id", UUID.class),
                row.getString("repository"),
                row.getString("commit_sha"),
                row.getTimestamp("deployed_at").toInstant(),
                CheckState.valueOf(row.getString("state")),
                JSON.readValue(row.getString("signals"), new TypeReference<List<SignalResult>>() {}),
                row.getString("reason"),
                decided == null ? null : decided.toInstant());
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case DeploymentRegressedEvent e -> new DeploymentRegressed(
                    e.check().id(), e.check().repository(), e.check().commit(), e.check().deployedAt());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
