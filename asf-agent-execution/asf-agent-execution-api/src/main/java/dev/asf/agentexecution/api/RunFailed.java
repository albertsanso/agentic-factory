package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/**
 * The run failed. {@code agentRole} and {@code attempts}, how often the run was claimed, are null in an event that an older
 * release recorded.
 * {@code task} is the ID of the task of a plan that the run worked on, and null for a run of a whole stage
 * and in an event of an older release.
 */
public record RunFailed(
        RunId runId,
        WorkItemId workItemId,
        String stage,
        String reason,
        String agentRole,
        Integer attempts,
        String task)
        implements DomainEvent {

    public RunFailed(
            RunId runId, WorkItemId workItemId, String stage, String reason, String agentRole, Integer attempts) {
        this(runId, workItemId, stage, reason, agentRole, attempts, null);
    }

    public RunFailed(RunId runId, WorkItemId workItemId, String stage, String reason) {
        this(runId, workItemId, stage, reason, null, null);
    }
}
