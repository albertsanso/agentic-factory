package dev.asf.quality.persistence.verification;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import dev.asf.quality.api.StageVerified;
import dev.asf.quality.api.Verdict;
import dev.asf.quality.core.domain.event.StageVerifiedEvent;
import dev.asf.quality.core.domain.model.Criteria;
import dev.asf.quality.core.domain.model.Verification;
import dev.asf.quality.core.domain.model.VerificationStatus;
import dev.asf.quality.core.domain.port.VerificationRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class VerificationRepositoryJdbc implements VerificationRepository {

    private static final String SELECT = "select * from quality.verification ";

    private final JdbcClient jdbc;
    private final Outbox outbox;

    VerificationRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void insertIfAbsent(Verification verification) {
        var criteria = verification.criteria();
        jdbc.sql("""
                insert into quality.verification
                    (id, work_item_id, run_id, stage, checks, fail_on, min_coverage, requested_at, status, attempts)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (id) do nothing""")
                .params(
                        verification.id(),
                        verification.workItemId().value(),
                        verification.runId().value(),
                        verification.stage(),
                        criteria.checks().stream().map(Enum::name).sorted().collect(Collectors.joining(",")),
                        criteria.failOn().name(),
                        criteria.minCoverage(),
                        at(verification.requestedAt()),
                        verification.status().name(),
                        verification.attempts())
                .update();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Verification> find(UUID id) {
        return jdbc.sql(SELECT + "where id = ?").param(id).query(VerificationRepositoryJdbc::map).optional();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Verification> findByWorkItem(WorkItemId workItemId) {
        return jdbc.sql(SELECT + "where work_item_id = ? order by requested_at, id")
                .param(workItemId.value())
                .query(VerificationRepositoryJdbc::map)
                .list();
    }

    @Override
    @Transactional
    public boolean update(UUID id, Consumer<Verification> change) {
        var held = jdbc.sql(SELECT + "where id = ? for update")
                .param(id)
                .query(VerificationRepositoryJdbc::map)
                .optional();
        held.ifPresent(verification -> apply(verification, change));
        return held.isPresent();
    }

    @Override
    @Transactional
    public Optional<Verification> updateNextClaimable(Instant now, Consumer<Verification> change) {
        var next = jdbc.sql(SELECT + """
                where status = 'PENDING' and (not_before is null or not_before <= ?)
                   or status = 'RUNNING' and lease_until < ?
                order by requested_at, id
                limit 1
                for update skip locked""")
                .params(at(now), at(now))
                .query(VerificationRepositoryJdbc::map)
                .optional();
        next.ifPresent(verification -> apply(verification, change));
        return next;
    }

    @Override
    @Transactional
    public void updateUnfinished(WorkItemId workItemId, Consumer<Verification> change) {
        jdbc.sql(SELECT + "where work_item_id = ? and status in ('PENDING', 'RUNNING') for update")
                .param(workItemId.value())
                .query(VerificationRepositoryJdbc::map)
                .list()
                .forEach(verification -> apply(verification, change));
    }

    private void apply(Verification verification, Consumer<Verification> change) {
        change.accept(verification);
        jdbc.sql("""
                update quality.verification set status = ?, attempts = ?, lease_until = ?, not_before = ?,
                    artifact_id = ?, reason = ?, finished_at = ?
                where id = ?""")
                .params(
                        verification.status().name(),
                        verification.attempts(),
                        at(verification.leaseUntil()),
                        at(verification.notBefore()),
                        verification.artifactId(),
                        verification.reason(),
                        at(verification.finishedAt()),
                        verification.id())
                .update();
        verification.getEvents().stream().map(VerificationRepositoryJdbc::published).forEach(outbox::append);
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case StageVerifiedEvent e -> new StageVerified(
                    e.verificationId(),
                    e.workItemId(),
                    e.runId(),
                    e.stage(),
                    Verdict.valueOf(e.result().name()),
                    e.text());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }

    private static Verification map(ResultSet row, int number) throws SQLException {
        var checks = row.getString("checks");
        return Verification.createExisting(
                row.getObject("id", UUID.class),
                new WorkItemId(row.getObject("work_item_id", UUID.class)),
                new RunId(row.getObject("run_id", UUID.class)),
                row.getString("stage"),
                new Criteria(
                        checks.isEmpty()
                                ? java.util.Set.of()
                                : Arrays.stream(checks.split(",")).map(QualityCheck::valueOf).collect(Collectors.toSet()),
                        Severity.valueOf(row.getString("fail_on")),
                        row.getObject("min_coverage", Integer.class)),
                instant(row, "requested_at"),
                VerificationStatus.valueOf(row.getString("status")),
                row.getInt("attempts"),
                instant(row, "lease_until"),
                instant(row, "not_before"),
                row.getObject("artifact_id", UUID.class),
                row.getString("reason"),
                instant(row, "finished_at"));
    }

    private static OffsetDateTime at(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
