package dev.asf.changedelivery.persistence.deployment;

import dev.asf.changedelivery.api.ChangesDeployed;
import dev.asf.changedelivery.api.DeploymentRecorded;
import dev.asf.changedelivery.api.ProductionDeployed;
import dev.asf.changedelivery.api.ReleaseDeployed;
import dev.asf.changedelivery.core.domain.event.ChangesDeployedEvent;
import dev.asf.changedelivery.core.domain.event.DeploymentRecordedEvent;
import dev.asf.changedelivery.core.domain.event.ProductionDeployedEvent;
import dev.asf.changedelivery.core.domain.event.ReleaseDeployedEvent;
import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
                            (id, project, number, repository, commit_sha, environment, deployed_at, url, platform_id,
                             reported_by)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict do nothing""")
                .params(
                        deployment.id(), deployment.project(), deployment.number(), deployment.repository(),
                        deployment.commit(), deployment.environment(), Timestamp.from(deployment.at()), deployment.url(),
                        deployment.platformId(), deployment.reportedBy())
                .update();
        if (added > 0) {
            publish(deployment);
        }
        return added > 0;
    }

    @Override
    @Transactional
    public boolean claim(Deployment deployment) {
        var claimed = jdbc.sql("""
                        update change_delivery.deployment set project = ?, number = ?
                        where id = ? and project is null""")
                .params(deployment.project(), deployment.number(), deployment.id())
                .update();
        if (claimed > 0) {
            publish(deployment);
        }
        return claimed > 0;
    }

    @Override
    @Transactional
    public void publish(Deployment deployment) {
        deployment.getEvents().stream().map(DeploymentRepositoryJdbc::published).forEach(outbox::append);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Deployment> unclaimed(String repository, String commit) {
        return jdbc.sql("""
                        select * from change_delivery.deployment
                        where repository = ? and commit_sha = ? and project is null
                        order by deployed_at, environment""")
                .params(repository, commit)
                .query((row, _) -> deployment(row))
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Deployment> find(UUID id) {
        return jdbc.sql("select * from change_delivery.deployment where id = ?")
                .param(id)
                .query((row, _) -> deployment(row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Deployment> latest(String repository, String environment, Instant until, int limit) {
        return jdbc.sql("""
                        select * from change_delivery.deployment
                        where repository = ? and environment = ? and deployed_at <= ?
                        order by deployed_at desc limit ?""")
                .params(repository, environment, Timestamp.from(until), limit)
                .query((row, _) -> deployment(row))
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Deployment> before(Deployment deployment) {
        return jdbc.sql("""
                        select * from change_delivery.deployment
                        where repository = ? and environment = ? and deployed_at < ?
                        order by deployed_at desc limit 1""")
                .params(deployment.repository(), deployment.environment(), Timestamp.from(deployment.at()))
                .query((row, _) -> deployment(row))
                .optional();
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
        var number = row.getInt("number");
        var release = row.wasNull() ? null : number;
        return Deployment.createExisting(
                row.getObject("id", UUID.class),
                row.getString("project"),
                release,
                row.getString("repository"),
                row.getString("commit_sha"),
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
            case ProductionDeployedEvent e -> new ProductionDeployed(
                    e.deployment().id(), e.deployment().repository(), e.deployment().commit(),
                    e.deployment().at(), e.deployment().reportedBy());
            case ChangesDeployedEvent e -> new ChangesDeployed(
                    e.deployment().repository(), e.deployment().at(), e.workItems());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
