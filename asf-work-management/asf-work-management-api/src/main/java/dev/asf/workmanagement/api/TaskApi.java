package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.UUID;

/**
 * The tasks of the plan of a work item, for the orchestrator. While tasks run, the work item waits for one pass through
 * their stage, which has the ID of a run but is none; {@link TasksFinished} or {@link TasksBlocked} ends it.
 *
 * <p>Every method that reports an outcome is idempotent, ignores one that nobody waits for any more, starts what can start
 * then, and answers with what must be requested. Nothing starts while the work item is paused; a resume requests the stage.
 */
public interface TaskApi {

    /**
     * Whether the pass {@code pass} through a stage with tasks works on them: not if all are done, and the stage is
     * entered again for a rework of the whole change.
     */
    boolean runsTasks(WorkItemId id, RunId pass);

    /**
     * Starts the pass {@code pass}: with the tasks of the plan the first time, and later with those that are left, the
     * blocked ones among them if the last pass ended for them.
     */
    TaskWork enter(WorkItemId id, String stage, RunId pass, int maxParallel, NewPlan plan);

    TaskWork succeeded(WorkItemId id, String task, RunId runId);

    TaskWork failed(WorkItemId id, String task, RunId runId, String reason);

    TaskWork merged(WorkItemId id, String task, UUID mergeId);

    TaskWork conflicted(WorkItemId id, String task, UUID mergeId, List<String> files);

    TaskWork mergeFailed(WorkItemId id, String task, UUID mergeId, String reason);

    /** In the order of the plan; empty for work without tasks, or before they start. */
    List<TaskView> tasks(WorkItemId id);

    /** What the run {@code runId} planned. */
    record NewPlan(RunId runId, List<NewTask> tasks) {

        public NewPlan {
            tasks = List.copyOf(tasks);
        }
    }

    record NewTask(String id, String title, List<String> dependsOn, List<String> criteria) {

        public NewTask {
            dependsOn = List.copyOf(dependsOn);
            criteria = List.copyOf(criteria);
        }
    }
}
