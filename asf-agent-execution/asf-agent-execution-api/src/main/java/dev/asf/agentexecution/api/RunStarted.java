package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/**
 * {@code agentRole} and {@code agentVersion} are null in events from before they were named. {@code task} is the ID of the
 * task of a plan that the run works on, or null.
 */
public record RunStarted(
        RunId runId,
        WorkItemId workItemId,
        String stage,
        int attempt,
        String agentRole,
        String agentVersion,
        String task)
        implements DomainEvent {

    public RunStarted(
            RunId runId, WorkItemId workItemId, String stage, int attempt, String agentRole, String agentVersion) {
        this(runId, workItemId, stage, attempt, agentRole, agentVersion, null);
    }
}
