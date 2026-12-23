package dev.asf.quality.persistence.evaluation;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import dev.asf.quality.api.EvaluationEnded;
import dev.asf.quality.api.EvaluationRequested;
import dev.asf.quality.core.domain.event.EvaluationEndedEvent;
import dev.asf.quality.core.domain.event.EvaluationRequestedEvent;
import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.EvaluationStatus;
import dev.asf.quality.core.domain.model.SuiteRef;
import dev.asf.quality.core.domain.model.Trial;
import dev.asf.quality.core.domain.port.EvaluationRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Evaluations in the table {@code evaluation}. The suites and trials are one JSON column, as they are only read and
 * written with their evaluation; every change locks the row first.
 */
@Repository
public class EvaluationRepositoryJdbc implements EvaluationRepository {

    private static final String SELECT = "select * from quality.evaluation ";

    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final JsonMapper json;

    EvaluationRepositoryJdbc(JdbcClient jdbc, Outbox outbox, JsonMapper json) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.json = json;
    }

    /** The JSON column. */
    record Data(List<SuiteRef> suites, List<Trial> trials) {}

    @Override
    @Transactional
    public void add(Evaluation evaluation) {
        jdbc.sql("""
                insert into quality.evaluation
                    (id, role, version, status, limit_usd, requester, reason, created_at, ended_at, data)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)""")
                .params(
                        evaluation.id(),
                        evaluation.role(),
                        evaluation.version(),
                        evaluation.status().name(),
                        evaluation.limitUsd(),
                        evaluation.requester(),
                        evaluation.reason(),
                        at(evaluation.createdAt()),
                        at(evaluation.endedAt()),
                        data(evaluation))
                .update();
        publish(evaluation);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Evaluation> find(UUID id) {
        return jdbc.sql(SELECT + "where id = ?").param(id).query(this::map).optional();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Evaluation> ofRole(String role) {
        return jdbc.sql(SELECT + "where role = ? order by seq").param(role).query(this::map).list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Evaluation> all() {
        return jdbc.sql(SELECT + "order by seq").query(this::map).list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Evaluation> running() {
        return jdbc.sql(SELECT + "where status = 'RUNNING' order by seq").query(this::map).list();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> findByRun(UUID run) {
        var trial = json.writeValueAsString(List.of(java.util.Map.of("run", run)));
        return jdbc.sql("select id from quality.evaluation where data -> 'trials' @> ?::jsonb")
                .param(trial)
                .query(UUID.class)
                .optional();
    }

    @Override
    @Transactional
    public boolean update(UUID id, Predicate<Evaluation> change) {
        var held = jdbc.sql(SELECT + "where id = ? for update").param(id).query(this::map).optional();
        if (held.isEmpty() || !change.test(held.get())) {
            return false;
        }
        var evaluation = held.get();
        jdbc.sql("""
                update quality.evaluation
                set status = ?, limit_usd = ?, reason = ?, ended_at = ?, data = ?::jsonb
                where id = ?""")
                .params(
                        evaluation.status().name(),
                        evaluation.limitUsd(),
                        evaluation.reason(),
                        at(evaluation.endedAt()),
                        data(evaluation),
                        evaluation.id())
                .update();
        publish(evaluation);
        return true;
    }

    @Override
    @Transactional
    public <T> T exclusively(String role, Supplier<T> action) {
        jdbc.sql("select pg_advisory_xact_lock(hashtext('quality.evaluation'), hashtext(?))")
                .param(role)
                .query((_, _) -> true)
                .single();
        return action.get();
    }

    private String data(Evaluation evaluation) {
        return json.writeValueAsString(new Data(evaluation.suites(), evaluation.trials()));
    }

    private void publish(Evaluation evaluation) {
        evaluation.getEvents().stream().map(EvaluationRepositoryJdbc::published).forEach(outbox::append);
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case EvaluationRequestedEvent e -> new EvaluationRequested(
                    e.evaluationId(), e.role(), e.version(), e.actor());
            case EvaluationEndedEvent e -> new EvaluationEnded(
                    e.evaluationId(), e.role(), e.version(), e.complete(), e.runs());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }

    private Evaluation map(ResultSet row, int number) throws SQLException {
        var data = json.readValue(row.getString("data"), Data.class);
        return Evaluation.createExisting(
                row.getObject("id", UUID.class),
                row.getString("role"),
                row.getString("version"),
                data.suites(),
                row.getBigDecimal("limit_usd"),
                row.getString("requester"),
                instant(row, "created_at"),
                EvaluationStatus.valueOf(row.getString("status")),
                row.getString("reason"),
                instant(row, "ended_at"),
                data.trials());
    }

    private static OffsetDateTime at(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
