package dev.asf.workmanagement.persistence.taskplan;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import dev.asf.workmanagement.core.domain.model.PlannedTask;
import dev.asf.workmanagement.core.domain.model.TaskPlan;
import dev.asf.workmanagement.core.domain.model.TaskProgress;
import dev.asf.workmanagement.core.domain.model.TaskState;
import dev.asf.workmanagement.core.domain.port.TaskPlanRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import dev.asf.workmanagement.persistence.workitem.WorkItemRepositoryJpa;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The plans, in the tables {@code task_plan} and {@code plan_task}. Plain JDBC. */
@Repository
public class TaskPlanRepositoryJdbc implements TaskPlanRepository {

    private final JdbcClient jdbc;
    private final WorkItemRepository workItems;
    private final Outbox outbox;

    TaskPlanRepositoryJdbc(JdbcClient jdbc, WorkItemRepository workItems, Outbox outbox) {
        this.jdbc = jdbc;
        this.workItems = workItems;
        this.outbox = outbox;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TaskPlan> find(WorkItemId id) {
        var plan = jdbc.sql("""
                        select stage, plan_run, max_parallel, pass, ended
                        from work_management.task_plan where work_item_id = ?""")
                .param(id.value())
                .query((row, _) -> TaskPlan.createExisting(
                        id,
                        row.getString("stage"),
                        new RunId(row.getObject("plan_run", UUID.class)),
                        row.getInt("max_parallel"),
                        new RunId(row.getObject("pass", UUID.class)),
                        row.getBoolean("ended")))
                .optional();
        plan.ifPresent(found -> jdbc.sql("""
                        select id, title, depends_on, criteria, state, runs, result, merge, files, resolving, included,
                               reason
                        from work_management.plan_task where work_item_id = ? order by position""")
                .param(id.value())
                .query((row, _) -> {
                    found.add(task(row), progress(row));
                    return true;
                })
                .list());
        return plan;
    }

    /** The lock on the row of the work item also keeps everybody else from its plan. */
    @Override
    @Transactional
    public boolean update(WorkItemId id, Change change) {
        return workItems.update(id, workItem -> {
            var plan = change.apply(workItem, find(id).orElse(null));
            if (plan != null) {
                save(plan);
            }
        });
    }

    private void save(TaskPlan plan) {
        jdbc.sql("""
                        insert into work_management.task_plan
                            (work_item_id, stage, plan_run, max_parallel, pass, ended)
                        values (?, ?, ?, ?, ?, ?)
                        on conflict (work_item_id) do update set pass = excluded.pass, ended = excluded.ended""")
                .params(
                        plan.workItemId().value(),
                        plan.stage(),
                        plan.planRun().value(),
                        plan.maxParallel(),
                        plan.pass().value(),
                        plan.ended())
                .update();
        var tasks = plan.tasks();
        for (int position = 0; position < tasks.size(); position++) {
            var task = tasks.get(position);
            var progress = plan.progress(task.id());
            jdbc.sql("""
                            insert into work_management.plan_task
                                (work_item_id, position, id, title, depends_on, criteria, state, runs, result, merge,
                                 files, resolving, included, reason)
                            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            on conflict (work_item_id, position) do update
                            set state = excluded.state, runs = excluded.runs, result = excluded.result,
                                merge = excluded.merge, files = excluded.files, resolving = excluded.resolving,
                                included = excluded.included, reason = excluded.reason""")
                    .params(
                            plan.workItemId().value(),
                            position,
                            task.id(),
                            task.title(),
                            texts(task.dependsOn()),
                            texts(task.criteria()),
                            progress.state().name(),
                            progress.runs().stream().map(RunId::value).toArray(UUID[]::new),
                            progress.result() == null ? null : progress.result().value(),
                            progress.merge(),
                            texts(progress.files()),
                            progress.resolving(),
                            texts(progress.included()),
                            progress.reason())
                    .update();
        }
        plan.getEvents().stream().map(WorkItemRepositoryJpa::published).forEach(outbox::append);
    }

    private static PlannedTask task(ResultSet row) throws SQLException {
        return new PlannedTask(
                row.getString("id"), row.getString("title"), texts(row, "depends_on"), texts(row, "criteria"));
    }

    private static TaskProgress progress(ResultSet row) throws SQLException {
        var result = row.getObject("result", UUID.class);
        return new TaskProgress(
                TaskState.valueOf(row.getString("state")),
                Arrays.stream((UUID[]) row.getArray("runs").getArray()).map(RunId::new).toList(),
                result == null ? null : new RunId(result),
                row.getObject("merge", UUID.class),
                texts(row, "files"),
                row.getBoolean("resolving"),
                texts(row, "included"),
                row.getString("reason"));
    }

    private static String[] texts(List<String> values) {
        return values.toArray(String[]::new);
    }

    private static List<String> texts(ResultSet row, String column) throws SQLException {
        return List.of((String[]) row.getArray(column).getArray());
    }
}
