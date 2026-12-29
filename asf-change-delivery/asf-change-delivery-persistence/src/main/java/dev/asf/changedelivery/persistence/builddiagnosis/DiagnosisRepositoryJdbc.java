package dev.asf.changedelivery.persistence.builddiagnosis;

import dev.asf.changedelivery.api.DeliveryFailed;
import dev.asf.changedelivery.api.DiagnosisPosted;
import dev.asf.changedelivery.api.DiagnosisPrepared;
import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.DiagnosisPostedEvent;
import dev.asf.changedelivery.core.domain.event.DiagnosisPreparedEvent;
import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.changedelivery.core.domain.model.DiagnosedBuild;
import dev.asf.changedelivery.core.domain.model.DiagnosisState;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Plain JDBC: what the build showed is written once, as JSON, and read as a whole. */
@Repository
public class DiagnosisRepositoryJdbc implements DiagnosisRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String SELECT = "select * from change_delivery.build_diagnosis ";
    private static final String UNFINISHED = " and state not in ('POSTED', 'WITHDRAWN')";

    private final JdbcClient jdbc;
    private final Outbox outbox;

    DiagnosisRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<BuildDiagnosis> find(WorkItemId workItemId) {
        return jdbc.sql(SELECT + "where work_item_id = ?")
                .param(workItemId.value())
                .query((row, _) -> diagnosis(row))
                .optional();
    }

    /** Joins the transaction of the caller, as for reviews. */
    @Override
    @Transactional
    public Optional<WorkItemId> insertUnlessInProgress(BuildDiagnosis diagnosis) {
        var inserted = jdbc.sql("""
                        insert into change_delivery.build_diagnosis
                            (work_item_id, repository, github, number, url, commit_id, branch, since_commit, state,
                             created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict do nothing""")
                .params(
                        diagnosis.workItemId().value(), diagnosis.repository(), diagnosis.github(), diagnosis.number(),
                        diagnosis.url(), diagnosis.commit(), diagnosis.branch(), diagnosis.sinceCommit(),
                        diagnosis.state().name(), Timestamp.from(diagnosis.createdAt()))
                .update();
        if (inserted > 0) {
            return Optional.empty();
        }
        return diagnosis.number() != null
                ? inProgress("number = ?", diagnosis.github(), diagnosis.number())
                : inProgress("number is null and branch = ?", diagnosis.github(), diagnosis.branch());
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<WorkItemId> findInProgress(String github, int number) {
        return inProgress("number = ?", github, number);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<WorkItemId> findByCommit(String github, String commit) {
        return jdbc.sql("""
                        select work_item_id from change_delivery.build_diagnosis
                        where github = ? and commit_id = ? order by created_at desc limit 1""")
                .params(github, commit)
                .query((row, _) -> new WorkItemId(row.getObject(1, UUID.class)))
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<WorkItemId> findRepeating() {
        return jdbc.sql("""
                        select work_item_id from change_delivery.build_diagnosis
                        where state = 'REPEATING' order by created_at""")
                .query((row, _) -> new WorkItemId(row.getObject(1, UUID.class)))
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean update(WorkItemId workItemId, Predicate<BuildDiagnosis> change, Runnable alongside) {
        var found = jdbc.sql(SELECT + "where work_item_id = ? for update")
                .param(workItemId.value())
                .query((row, _) -> diagnosis(row))
                .optional();
        if (found.isEmpty() || !change.test(found.get())) {
            return false;
        }
        alongside.run();
        var diagnosis = found.get();
        jdbc.sql("""
                        update change_delivery.build_diagnosis
                        set state = ?, build = cast(? as jsonb), comment_url = ?, reason = ?
                        where work_item_id = ?""")
                .params(
                        diagnosis.state().name(),
                        diagnosis.build() == null ? null : JSON.writeValueAsString(diagnosis.build()),
                        diagnosis.commentUrl(),
                        diagnosis.reason(),
                        workItemId.value())
                .update();
        diagnosis.getEvents().stream().map(DiagnosisRepositoryJdbc::published).forEach(outbox::append);
        return true;
    }

    private Optional<WorkItemId> inProgress(String condition, String github, Object value) {
        return jdbc.sql("select work_item_id from change_delivery.build_diagnosis where github = ? and " + condition
                        + UNFINISHED)
                .params(github, value)
                .query((row, _) -> new WorkItemId(row.getObject(1, UUID.class)))
                .optional();
    }

    private static BuildDiagnosis diagnosis(ResultSet row) throws SQLException {
        var build = row.getString("build");
        var number = row.getObject("number", Integer.class);
        return BuildDiagnosis.createExisting(
                new WorkItemId(row.getObject("work_item_id", UUID.class)),
                row.getString("repository"),
                row.getString("github"),
                number,
                row.getString("url"),
                row.getString("commit_id"),
                row.getString("branch"),
                row.getString("since_commit"),
                DiagnosisState.valueOf(row.getString("state")),
                build == null ? null : JSON.readValue(build, DiagnosedBuild.class),
                row.getString("comment_url"),
                row.getString("reason"),
                row.getTimestamp("created_at").toInstant());
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case DiagnosisPreparedEvent e -> new DiagnosisPrepared(e.workItemId());
            case DiagnosisPostedEvent e -> new DiagnosisPosted(
                    e.workItemId(), e.runId(), e.repository(), e.commit(), e.url(), e.number(), e.flaky(), e.author());
            case DeliveryFailedEvent e -> new DeliveryFailed(e.workItemId(), e.runId(), e.reason());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
