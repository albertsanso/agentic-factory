package dev.asf.operations.persistence.incident;

import dev.asf.operations.core.domain.model.Alert;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.model.IncidentState;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import org.albertsanso.commons.event.Event;
import dev.asf.operations.api.IncidentOpened;
import dev.asf.operations.api.IncidentPrepared;
import dev.asf.operations.api.IncidentReported;
import dev.asf.operations.core.domain.event.IncidentOpenedEvent;
import dev.asf.operations.core.domain.event.IncidentPreparedEvent;
import dev.asf.operations.core.domain.event.IncidentReportedEvent;
import dev.asf.operations.core.domain.model.Analysis;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.function.Supplier;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class IncidentRepositoryJdbc implements IncidentRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcClient jdbc;

    private final Outbox outbox;

    IncidentRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Incident> findOpen(String repository, String fingerprint) {
        return jdbc.sql("""
                        select * from operations.incident
                        where repository = ? and fingerprint = ? and state <> 'CLOSED'""")
                .params(repository, fingerprint)
                .query((row, _) -> incident(row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Incident> find(UUID id) {
        return jdbc.sql("select * from operations.incident where id = ?")
                .param(id)
                .query((row, _) -> incident(row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Incident> findByWorkItem(UUID workItemId) {
        return jdbc.sql("select * from operations.incident where work_item_id = ?")
                .param(workItemId)
                .query((row, _) -> incident(row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Incident> latest(Collection<String> repositories, int limit) {
        if (repositories.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        select * from operations.incident where repository in (:repositories)
                        order by opened_at desc limit :limit""")
                .param("repositories", repositories)
                .param("limit", limit)
                .query((row, _) -> incident(row))
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Incident> analysing(String repository) {
        return jdbc.sql("select * from operations.incident where repository = ? and state = 'ANALYSING'")
                .param(repository)
                .query((row, _) -> incident(row))
                .list();
    }

    @Override
    @Transactional
    public <T> T exclusively(String repository, Supplier<T> work) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(?, 0))")
                .param("operations.incident:" + repository)
                .query((_, _) -> 0)
                .single();
        return work.get();
    }

    @Override
    @Transactional
    public boolean add(Incident incident) {
        var added = jdbc.sql("""
                        insert into operations.incident
                            (id, repository, fingerprint, opened_at, state, alerts, received, version, analysis,
                             work_item_id)
                        values (?, ?, ?, ?, ?, cast(? as jsonb), ?, ?, cast(? as jsonb), ?)
                        on conflict do nothing""")
                        .params(
                                incident.id(), incident.repository(), incident.fingerprint(),
                                Timestamp.from(incident.openedAt()), incident.state().name(),
                                JSON.writeValueAsString(incident.alerts()), incident.received(), incident.version(),
                                JSON.writeValueAsString(incident.analysis()), incident.analysis().workItem())
                        .update()
                > 0;
        if (added) {
            publish(incident);
        }
        return added;
    }

    @Override
    @Transactional
    public boolean update(Incident incident) {
        var updated = jdbc.sql("""
                        update operations.incident
                        set state = ?, alerts = cast(? as jsonb), received = ?, analysis = cast(? as jsonb),
                            work_item_id = ?, version = version + 1
                        where id = ? and version = ?""")
                        .params(
                                incident.state().name(), JSON.writeValueAsString(incident.alerts()),
                                incident.received(), JSON.writeValueAsString(incident.analysis()),
                                incident.analysis().workItem(), incident.id(), incident.version())
                        .update()
                > 0;
        if (updated) {
            publish(incident);
        }
        return updated;
    }

    private void publish(Incident incident) {
        incident.getEvents().stream().map(IncidentRepositoryJdbc::published).forEach(outbox::append);
    }

    private static DomainEvent published(Event event) {
        return switch (event) {
            case IncidentOpenedEvent e -> new IncidentOpened(e.incident().id(), e.incident().repository());
            case IncidentPreparedEvent e -> new IncidentPrepared(
                    e.incident().id(), new WorkItemId(e.incident().analysis().workItem()));
            case IncidentReportedEvent e -> new IncidentReported(
                    e.incident().id(),
                    new WorkItemId(e.incident().analysis().workItem()),
                    new RunId(e.incident().analysis().run()));
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }

    private static Incident incident(ResultSet row) throws SQLException {
        return Incident.createExisting(
                row.getObject("id", UUID.class),
                row.getString("repository"),
                row.getString("fingerprint"),
                row.getTimestamp("opened_at").toInstant(),
                IncidentState.valueOf(row.getString("state")),
                JSON.readValue(row.getString("alerts"), new TypeReference<List<Alert>>() {}),
                row.getInt("received"),
                row.getLong("version"),
                JSON.readValue(row.getString("analysis"), Analysis.class));
    }
}
