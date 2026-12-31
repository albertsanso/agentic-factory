package dev.asf.changedelivery.persistence.release;

import dev.asf.changedelivery.api.ReleaseRequested;
import dev.asf.changedelivery.api.ReleaseCancelled;
import dev.asf.changedelivery.api.ReleaseChanged;
import dev.asf.changedelivery.api.ReleaseDecided;
import dev.asf.changedelivery.api.ReleasePrepared;
import dev.asf.changedelivery.api.ReleaseSigned;
import dev.asf.changedelivery.api.ReleaseStatementMade;
import dev.asf.changedelivery.api.ReleaseStatementWithdrawn;
import dev.asf.changedelivery.api.ReleaseSubmitted;
import dev.asf.changedelivery.api.ReleaseTagged;
import dev.asf.changedelivery.api.ReleaseTakenBack;
import dev.asf.changedelivery.core.domain.event.ReleaseActionEvent;
import dev.asf.changedelivery.core.domain.event.ReleaseRequestedEvent;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.ReleaseSubmission;
import dev.asf.changedelivery.core.domain.model.Statement;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Plain JDBC: what a release holds and how it was signed is written and read as a whole, as JSON. */
@Repository
public class ReleaseRepositoryJdbc implements ReleaseRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SELECT = "select * from change_delivery.release ";

    private final JdbcClient jdbc;
    private final Outbox outbox;

    ReleaseRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<Release> find(String project, int number) {
        return jdbc.sql(SELECT + "where project = ? and number = ?")
                .params(project, number)
                .query((row, _) -> release(row))
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<Release> all(String project) {
        return jdbc.sql(SELECT + "where project = ? order by number desc")
                .param(project)
                .query((row, _) -> release(row))
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<Release> inSignOff() {
        return jdbc.sql(SELECT + "where state = 'IN_SIGN_OFF' order by created_at, project, number")
                .query((row, _) -> release(row))
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<Release> holding(String repository) {
        return jdbc.sql(SELECT + "where state <> 'CANCELLED' and ranges @> cast(? as jsonb) order by number")
                .param(JSON.writeValueAsString(List.of(java.util.Map.of("repository", repository))))
                .query((row, _) -> release(row))
                .list();
    }

    @Override
    @Transactional
    public boolean insert(Release release) {
        var inserted = jdbc.sql("""
                        insert into change_delivery.release
                            (project, number, version, state, revision, created_by, created_at, reading, ranges,
                             statements, notes, submissions)
                        values (?, ?, ?, ?, ?, ?, ?, ?, cast(? as jsonb), cast(? as jsonb), ?, cast(? as jsonb))
                        on conflict do nothing""")
                .params(
                        release.project(), release.number(), release.version(), release.state().name(),
                        release.revision(), release.createdBy(), Timestamp.from(release.createdAt()),
                        release.reading(), JSON.writeValueAsString(release.ranges()),
                        JSON.writeValueAsString(release.statements()), release.notes(),
                        JSON.writeValueAsString(release.submissions()))
                .update();
        if (inserted > 0) {
            publish(release);
        }
        return inserted > 0;
    }

    @Override
    @Transactional
    public boolean update(Release release) {
        return store(release, () -> {});
    }

    @Override
    @Transactional
    public boolean update(Release release, Runnable alongside) {
        return store(release, alongside);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean commit(Release release) {
        return store(release, () -> {});
    }

    private boolean store(Release release, Runnable alongside) {
        var updated = jdbc.sql("""
                        update change_delivery.release
                        set state = ?, revision = revision + 1, reading = ?, ranges = cast(? as jsonb),
                            statements = cast(? as jsonb), notes = ?, submissions = cast(? as jsonb)
                        where project = ? and number = ? and revision = ?""")
                .params(
                        release.state().name(), release.reading(), JSON.writeValueAsString(release.ranges()),
                        JSON.writeValueAsString(release.statements()), release.notes(),
                        JSON.writeValueAsString(release.submissions()), release.project(), release.number(),
                        release.revision())
                .update();
        if (updated > 0) {
            publish(release);
            alongside.run();
        }
        return updated > 0;
    }

    private void publish(Release release) {
        release.getEvents().stream().map(ReleaseRepositoryJdbc::published).forEach(outbox::append);
    }

    private static Release release(ResultSet row) throws SQLException {
        return Release.createExisting(
                row.getString("project"),
                row.getInt("number"),
                row.getString("version"),
                ReleaseState.valueOf(row.getString("state")),
                row.getInt("revision"),
                row.getString("created_by"),
                row.getTimestamp("created_at").toInstant(),
                JSON.readValue(row.getString("ranges"), new TypeReference<List<ReleaseRange>>() {}),
                JSON.readValue(row.getString("statements"), new TypeReference<List<Statement>>() {}),
                row.getBoolean("reading"),
                row.getString("notes"),
                JSON.readValue(row.getString("submissions"), new TypeReference<List<ReleaseSubmission>>() {}));
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case ReleaseRequestedEvent e -> new ReleaseRequested(e.project(), e.number());
            case ReleaseActionEvent e -> action(e);
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }

    private static DomainEvent action(ReleaseActionEvent e) {
        return switch (e.action()) {
            case PREPARED -> new ReleasePrepared(e.project(), e.number(), e.version(), e.actor());
            case CHANGED -> new ReleaseChanged(e.project(), e.number(), e.version(), e.actor());
            case STATEMENT_MADE ->
                new ReleaseStatementMade(e.project(), e.number(), e.version(), e.actor(), e.covers());
            case STATEMENT_WITHDRAWN ->
                new ReleaseStatementWithdrawn(e.project(), e.number(), e.version(), e.actor(), e.covers());
            case SUBMITTED -> new ReleaseSubmitted(e.project(), e.number(), e.version(), e.digest(), e.actor());
            case TAKEN_BACK -> new ReleaseTakenBack(e.project(), e.number(), e.version(), e.actor());
            case DECIDED -> new ReleaseDecided(
                    e.project(), e.number(), e.version(), e.digest(), e.actor(), e.role(), e.approved(), e.signed());
            case SIGNED -> new ReleaseSigned(e.project(), e.number(), e.version(), e.digest());
            case TAGGED -> new ReleaseTagged(
                    e.project(), e.number(), e.version(), e.digest(), e.covers().getFirst());
            case CANCELLED -> new ReleaseCancelled(e.project(), e.number(), e.version(), e.actor());
        };
    }
}
