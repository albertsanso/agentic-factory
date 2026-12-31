package dev.asf.changedelivery.persistence.deployment;

import dev.asf.changedelivery.api.DeploymentRecorded;
import dev.asf.changedelivery.api.ReleaseDeployed;
import dev.asf.changedelivery.core.domain.event.DeploymentRecordedEvent;
import dev.asf.changedelivery.core.domain.event.ReleaseDeployedEvent;
import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class DeploymentRepositoryJdbc implements DeploymentRepository {

    private final JdbcClient jdbc;
    private final Outbox outbox;

    DeploymentRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public boolean add(Deployment deployment) {
        var added = jdbc.sql("""
                        insert into change_delivery.deployment
                            (id, project, number, repository, environment, deployed_at, url, platform_id, reported_by)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict do nothing""")
                .params(
                        deployment.id(), deployment.project(), deployment.number(), deployment.repository(),
                        deployment.environment(), Timestamp.from(deployment.at()), deployment.url(),
                        deployment.platformId(), deployment.reportedBy())
                .update();
        if (added > 0) {
            deployment.getEvents().stream().map(DeploymentRepositoryJdbc::published).forEach(outbox::append);
        }
        return added > 0;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Deployment> of(String project, int number) {
        return jdbc.sql("""
                        select * from change_delivery.deployment where project = ? and number = ?
                        order by deployed_at, repository""")
                .params(project, number)
                .query((row, _) -> deployment(row))
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> platformIds(String repository) {
        return jdbc.sql("""
                        select platform_id from change_delivery.deployment
                        where repository = ? and platform_id is not null""")
                .param(repository)
                .query(Long.class)
                .list()
                .stream()
                .collect(Collectors.toSet());
    }

    private static Deployment deployment(ResultSet row) throws SQLException {
        var platformId = row.getLong("platform_id");
        var known = row.wasNull() ? null : platformId;
        return Deployment.createExisting(
                row.getObject("id", UUID.class),
                row.getString("project"),
                row.getInt("number"),
                row.getString("repository"),
                row.getString("environment"),
                row.getTimestamp("deployed_at").toInstant(),
                row.getString("url"),
                known,
                row.getString("reported_by"));
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case DeploymentRecordedEvent e -> new DeploymentRecorded(
                    e.deployment().project(), e.deployment().number(), e.version(), e.digest(),
                    e.deployment().repository(), e.deployment().environment(), e.deployment().reportedBy());
            case ReleaseDeployedEvent e -> new ReleaseDeployed(
                    e.deployment().project(), e.deployment().number(), e.version(), e.deployment().repository(),
                    e.deployment().environment(), e.deployment().at(), e.workItems());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
