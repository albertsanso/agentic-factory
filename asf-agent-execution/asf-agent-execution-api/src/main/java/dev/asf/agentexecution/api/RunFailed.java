package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/**
 * The run failed. {@code agentRole} and {@code attempts}, how often the run was claimed, are null in an event that an older
 * release recorded.
 */
public record RunFailed(
        RunId runId,
        WorkItemId workItemId,
        String stage,
        String reason,
        String agentRole,
        Integer attempts)
        implements DomainEvent {

    public RunFailed(RunId runId, WorkItemId workItemId, String stage, String reason) {
        this(runId, workItemId, stage, reason, null, null);
    }
}
