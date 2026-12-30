package dev.asf.changedelivery.persistence.release;

import dev.asf.changedelivery.api.ReleaseRequested;
import dev.asf.changedelivery.core.domain.event.ReleaseRequestedEvent;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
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

/** Plain JDBC: what a release holds is written and read as a whole, as JSON. */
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
    @Transactional
    public boolean insert(Release release) {
        var inserted = jdbc.sql("""
                        insert into change_delivery.release
                            (project, number, version, state, revision, created_by, created_at, reading, ranges,
                             statements, notes)
                        values (?, ?, ?, ?, ?, ?, ?, ?, cast(? as jsonb), cast(? as jsonb), ?)
                        on conflict do nothing""")
                .params(
                        release.project(), release.number(), release.version(), release.state().name(),
                        release.revision(), release.createdBy(), Timestamp.from(release.createdAt()),
                        release.reading(), JSON.writeValueAsString(release.ranges()),
                        JSON.writeValueAsString(release.statements()), release.notes())
                .update();
        if (inserted > 0) {
            publish(release);
        }
        return inserted > 0;
    }

    @Override
    @Transactional
    public boolean update(Release release) {
        var updated = jdbc.sql("""
                        update change_delivery.release
                        set state = ?, revision = revision + 1, reading = ?, ranges = cast(? as jsonb),
                            statements = cast(? as jsonb), notes = ?
                        where project = ? and number = ? and revision = ?""")
                .params(
                        release.state().name(), release.reading(), JSON.writeValueAsString(release.ranges()),
                        JSON.writeValueAsString(release.statements()), release.notes(), release.project(),
                        release.number(), release.revision())
                .update();
        if (updated > 0) {
            publish(release);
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
                row.getString("notes"));
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case ReleaseRequestedEvent e -> new ReleaseRequested(e.project(), e.number());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
