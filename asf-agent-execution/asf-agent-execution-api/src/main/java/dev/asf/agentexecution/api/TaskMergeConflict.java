package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.UUID;

/**
 * The changes of a task conflict with the change of the work item in {@code files}. Nothing was merged. A run that names
 * {@code mergeId} starts from the conflict.
 */
public record TaskMergeConflict(
        UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId, List<String> files)
        implements DomainEvent {

    public TaskMergeConflict {
        files = List.copyOf(files);
    }
}
