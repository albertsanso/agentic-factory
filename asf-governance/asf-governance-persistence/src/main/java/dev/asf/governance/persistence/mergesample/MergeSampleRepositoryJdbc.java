package dev.asf.governance.persistence.mergesample;

import dev.asf.governance.api.MergeDrawn;
import dev.asf.governance.api.MergeReviewed;
import dev.asf.governance.core.domain.event.MergeDrawnEvent;
import dev.asf.governance.core.domain.event.MergeReviewedEvent;
import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.domain.model.MergeSampleState;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** {@code governance.merge_sample}. Plain JDBC: a lock on the row decides who reviewed first. */
@Repository
public class MergeSampleRepositoryJdbc implements MergeSampleRepository {

    private static final String SAMPLES = """
            select work_item_id, project, requester, merge_commit, merged_at, state, decided_by, decided_at,
                   description
            from governance.merge_sample
            """;

    private final JdbcClient jdbc;
    private final Outbox outbox;

    public MergeSampleRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void insertIfAbsent(MergeSample sample) {
        var added = jdbc.sql("""
                        insert into governance.merge_sample
                            (work_item_id, project, requester, merge_commit, merged_at, state)
                        values (?, ?, ?, ?, ?, ?)
                        on conflict (work_item_id) do nothing""")
                .params(
                        sample.workItemId().value(),
                        sample.project(),
                        sample.requester(),
                        sample.mergeCommit(),
                        Timestamp.from(sample.mergedAt()),
                        sample.state().name())
                .update();
        if (added == 1) {
            publish(sample);
        }
    }

    @Override
    public Optional<MergeSample> find(WorkItemId workItemId) {
        return jdbc.sql(SAMPLES + "where work_item_id = ?")
                .param(workItemId.value())
                .query(MergeSampleRepositoryJdbc::sample)
                .optional();
    }

    @Override
    public List<MergeSample> findAll(Collection<WorkItemId> workItemIds) {
        if (workItemIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(SAMPLES + "where work_item_id in (:ids)")
                .param("ids", workItemIds.stream().map(WorkItemId::value).toList())
                .query(MergeSampleRepositoryJdbc::sample)
                .list();
    }

    @Override
    public List<MergeSample> findWaiting() {
        return jdbc.sql(SAMPLES + "where state = 'WAITING' order by merged_at, work_item_id")
                .query(MergeSampleRepositoryJdbc::sample)
                .list();
    }

    @Override
    public int countWaiting(String project) {
        return jdbc.sql("select count(*) from governance.merge_sample where project = ? and state = 'WAITING'")
                .param(project)
                .query(Integer.class)
                .single();
    }

    @Override
    @Transactional
    public boolean update(WorkItemId workItemId, Consumer<MergeSample> change) {
        var sample = jdbc.sql(SAMPLES + "where work_item_id = ? for update")
                .param(workItemId.value())
                .query(MergeSampleRepositoryJdbc::sample)
                .optional();
        if (sample.isEmpty()) {
            return false;
        }
        var changed = sample.get();
        change.accept(changed);
        jdbc.sql("""
                        update governance.merge_sample
                        set state = ?, decided_by = ?, decided_at = ?, description = ?
                        where work_item_id = ?""")
                .params(
                        changed.state().name(),
                        changed.decidedBy(),
                        changed.decidedAt() == null ? null : Timestamp.from(changed.decidedAt()),
                        changed.description(),
                        workItemId.value())
                .update();
        publish(changed);
        return true;
    }

    private void publish(MergeSample sample) {
        for (var event : sample.getEvents()) {
            outbox.append(switch (event) {
                case MergeDrawnEvent drawn -> new MergeDrawn(drawn.workItemId(), drawn.drawn());
                case MergeReviewedEvent reviewed ->
                    new MergeReviewed(reviewed.workItemId(), reviewed.defect(), reviewed.actor());
                default -> throw new IllegalStateException("No published form of " + event.getClass());
            });
        }
    }

    private static MergeSample sample(ResultSet row, int number) throws SQLException {
        var decidedAt = row.getTimestamp("decided_at");
        return MergeSample.createExisting(
                new WorkItemId(row.getObject("work_item_id", java.util.UUID.class)),
                row.getString("project"),
                row.getString("requester"),
                row.getString("merge_commit"),
                row.getTimestamp("merged_at").toInstant(),
                MergeSampleState.valueOf(row.getString("state")),
                row.getString("decided_by"),
                decidedAt == null ? null : decidedAt.toInstant(),
                row.getString("description"));
    }
}
