package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/**
 * The run succeeded. {@code agentRole} and {@code attempts}, how often the run was claimed, are null in an event that an older
 * release recorded.
 */
public record RunCompleted(
        RunId runId,
        WorkItemId workItemId,
        String stage,
        String agentRole,
        Integer attempts)
        implements DomainEvent {

    public RunCompleted(RunId runId, WorkItemId workItemId, String stage) {
        this(runId, workItemId, stage, null, null);
    }
}
