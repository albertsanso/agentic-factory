package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.RunId;
import dev.asf.workmanagement.core.domain.model.TaskPlan;
import dev.asf.workmanagement.core.domain.model.TaskState;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What must be requested for the tasks of a plan: every run that has not ended and the current merge, or null. It holds
 * what was requested before too, as nobody knows whether that arrived.
 */
public record TaskRequests(List<Run> runs, Merge merge) {

    public static final TaskRequests NONE = new TaskRequests(List.of(), null);

    public TaskRequests {
        runs = List.copyOf(runs);
    }

    /** {@code resolves} is the merge whose conflict in {@code files} the run resolves, or null. */
    public record Run(String task, RunId run, UUID resolves, List<String> files) {

        public Run {
            files = List.copyOf(files);
        }
    }

    public record Merge(UUID id, String task, RunId run) {}

    static TaskRequests of(TaskPlan plan) {
        var runs = new ArrayList<Run>();
        Merge merge = null;
        for (var task : plan.tasks()) {
            var progress = plan.progress(task.id());
            if (progress.state() == TaskState.RUNNING) {
                runs.add(new Run(
                        task.id(),
                        progress.runs().getLast(),
                        progress.resolving() ? progress.merge() : null,
                        progress.files()));
            } else if (progress.state() == TaskState.MERGING && progress.merge() != null
                    && progress.files().isEmpty()) {
                merge = new Merge(progress.merge(), task.id(), progress.result());
            }
        }
        return new TaskRequests(runs, merge);
    }
}
