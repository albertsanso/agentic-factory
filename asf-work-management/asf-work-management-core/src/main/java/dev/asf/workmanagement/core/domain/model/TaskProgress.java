package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.UUID;

/**
 * Where one task stands.
 *
 * @param runs those that worked on it, oldest first; the last is the current one
 * @param result the run whose changes are to be merged, or null while there is none. Kept in a block, so that a merge that
 *     could not run is tried again without the task
 * @param merge the merge that was requested last and has not succeeded, or null
 * @param files those in conflict after {@code merge}, or none
 * @param resolving whether the last run resolves, or resolved, the conflict of {@code merge}
 * @param included the tasks whose changes were there when it started
 * @param reason why it is blocked, or null
 */
public record TaskProgress(
        TaskState state,
        List<RunId> runs,
        RunId result,
        UUID merge,
        List<String> files,
        boolean resolving,
        List<String> included,
        String reason) {

    static final TaskProgress NEW =
            new TaskProgress(TaskState.WAITING, List.of(), null, null, List.of(), false, List.of(), null);

    public TaskProgress {
        runs = List.copyOf(runs);
        files = List.copyOf(files);
        included = List.copyOf(included);
    }

    boolean runs(RunId run) {
        return state == TaskState.RUNNING && runs.getLast().equals(run);
    }

    boolean merges(UUID id) {
        return state == TaskState.MERGING && id.equals(merge) && files.isEmpty();
    }

    /** Whether an agent must resolve a conflict and has not started. */
    boolean inConflict() {
        return state == TaskState.MERGING && !files.isEmpty();
    }

    /** Whether it takes one of the places of tasks that run at the same time. */
    boolean active() {
        return state == TaskState.RUNNING || state == TaskState.MERGING;
    }

    TaskProgress started(RunId run, List<String> done) {
        return new TaskProgress(TaskState.RUNNING, plus(run), null, null, List.of(), false, done, null);
    }

    /** An agent resolves the conflict. The changes that conflicted stay the result, in case it does not succeed. */
    TaskProgress resolving(RunId run) {
        return new TaskProgress(TaskState.RUNNING, plus(run), result, merge, files, true, included, null);
    }

    TaskProgress succeeded() {
        return new TaskProgress(
                TaskState.MERGING, runs, runs.getLast(), null, List.of(), resolving, included, null);
    }

    TaskProgress merging(UUID id) {
        return new TaskProgress(TaskState.MERGING, runs, result, id, List.of(), resolving, included, null);
    }

    TaskProgress conflicted(List<String> conflicts) {
        return new TaskProgress(TaskState.MERGING, runs, result, merge, conflicts, false, included, null);
    }

    TaskProgress merged() {
        return new TaskProgress(TaskState.DONE, runs, result, null, List.of(), false, included, null);
    }

    TaskProgress blocked(String why) {
        return new TaskProgress(TaskState.BLOCKED, runs, result, null, List.of(), false, included, why);
    }

    /** Back to the merge if there are changes to merge, and else to the start. */
    TaskProgress resumed() {
        return new TaskProgress(
                result == null ? TaskState.WAITING : TaskState.MERGING,
                runs, result, null, List.of(), false, included, null);
    }

    private List<RunId> plus(RunId run) {
        var all = new java.util.ArrayList<>(runs);
        all.add(run);
        return all;
    }
}
