package dev.asf.agentexecution.persistence.taskmerge;

import dev.asf.agentexecution.api.TaskMergeConflict;
import dev.asf.agentexecution.api.TaskMergeFailed;
import dev.asf.agentexecution.api.TaskMerged;
import dev.asf.agentexecution.core.domain.event.AttemptEndedEvent;
import dev.asf.agentexecution.core.domain.event.TaskMergeConflictEvent;
import dev.asf.agentexecution.core.domain.event.TaskMergeFailedEvent;
import dev.asf.agentexecution.core.domain.event.TaskMergedEvent;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.agentexecution.core.domain.model.TaskMergeStatus;
import dev.asf.agentexecution.core.domain.port.TaskMergeRepository;
import dev.asf.agentexecution.persistence.sandboxremoval.SandboxRemovalRepositoryJdbc;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The merges, in the table {@code task_merge}. Plain JDBC. */
@Repository
public class TaskMergeRepositoryJdbc implements TaskMergeRepository {

    private static final String SELECT = """
            select id, work_item_id, stage, task, run_id, repository, status, attempt, due_at, ours_commit,
                   ours_change, ours_sha256, files
            from agent_execution.task_merge
            """;

    private final JdbcClient jdbc;
    private final Outbox outbox;

    TaskMergeRepositoryJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void insertIfAbsent(TaskMerge merge) {
        jdbc.sql("""
                        insert into agent_execution.task_merge
                            (id, work_item_id, stage, task, run_id, repository, status, attempt, due_at, files)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, '{}')
                        on conflict (id) do nothing""")
                .params(
                        merge.id(),
                        merge.workItemId().value(),
                        merge.stage(),
                        merge.task(),
                        merge.runId().value(),
                        merge.repository(),
                        merge.status().name(),
                        merge.attempt(),
                        Timestamp.from(merge.dueAt()))
                .update();
    }

    @Override
    public Optional<TaskMerge> find(UUID id) {
        return jdbc.sql(SELECT + "where id = ?")
                .param(id)
                .query((row, _) -> merge(row))
                .optional();
    }

    @Override
    @Transactional
    public Optional<TaskMerge> updateNextDue(Instant now, Consumer<TaskMerge> change) {
        var merge = jdbc.sql(SELECT + """
                        where status = 'PENDING' and due_at <= ?
                        order by due_at limit 1
                        for update skip locked""")
                .param(Timestamp.from(now))
                .query((row, _) -> merge(row))
                .optional();
        merge.ifPresent(change.andThen(this::save));
        return merge;
    }

    @Override
    @Transactional
    public boolean update(UUID id, Predicate<TaskMerge> change) {
        var merge = jdbc.sql(SELECT + "where id = ? for update")
                .param(id)
                .query((row, _) -> merge(row))
                .optional();
        if (merge.isEmpty() || !change.test(merge.get())) {
            return false;
        }
        save(merge.get());
        return true;
    }

    @Override
    @Transactional
    public void updatePending(WorkItemId workItemId, Consumer<TaskMerge> change) {
        jdbc.sql(SELECT + "where work_item_id = ? and status = 'PENDING' for update")
                .param(workItemId.value())
                .query((row, _) -> merge(row))
                .list()
                .forEach(change.andThen(this::save));
    }

    private void save(TaskMerge merge) {
        var ours = merge.ours();
        jdbc.sql("""
                        update agent_execution.task_merge
                        set status = ?, attempt = ?, due_at = ?, ours_commit = ?, ours_change = ?, ours_sha256 = ?,
                            files = ?
                        where id = ?""")
                .params(
                        merge.status().name(),
                        merge.attempt(),
                        Timestamp.from(merge.dueAt()),
                        ours == null ? null : ours.baseCommit(),
                        ours == null ? null : ours.changeSet(),
                        ours == null ? null : ours.sha256(),
                        merge.files().toArray(String[]::new),
                        merge.id())
                .update();
        for (var event : merge.getEvents()) {
            switch (event) {
                // Not an event for other contexts: the sandbox of the attempt is removed, until it is gone.
                case AttemptEndedEvent e -> SandboxRemovalRepositoryJdbc.record(jdbc, e.runId(), e.attempt());
                case TaskMergedEvent e -> outbox.append(
                        new TaskMerged(e.mergeId(), e.workItemId(), e.stage(), e.task(), e.runId()));
                case TaskMergeConflictEvent e -> outbox.append(new TaskMergeConflict(
                        e.mergeId(), e.workItemId(), e.stage(), e.task(), e.runId(), e.files()));
                case TaskMergeFailedEvent e -> outbox.append(new TaskMergeFailed(
                        e.mergeId(), e.workItemId(), e.stage(), e.task(), e.runId(), e.reason()));
                default -> throw new IllegalStateException("No published form of " + event.getClass());
            }
        }
    }

    private static TaskMerge merge(ResultSet row) throws SQLException {
        var commit = row.getString("ours_commit");
        return TaskMerge.createExisting(
                row.getObject("id", UUID.class),
                new WorkItemId(row.getObject("work_item_id", UUID.class)),
                row.getString("stage"),
                row.getString("task"),
                new RunId(row.getObject("run_id", UUID.class)),
                row.getString("repository"),
                TaskMergeStatus.valueOf(row.getString("status")),
                row.getInt("attempt"),
                row.getTimestamp("due_at").toInstant(),
                commit == null
                        ? null
                        : new RunStart(
                                commit, row.getObject("ours_change", UUID.class), row.getString("ours_sha256"), null),
                List.of((String[]) row.getArray("files").getArray()));
    }
}
