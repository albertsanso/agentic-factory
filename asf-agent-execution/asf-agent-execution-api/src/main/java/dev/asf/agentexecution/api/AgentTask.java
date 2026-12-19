package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.WorkItemId;

/**
 * {@code prompt} is the system prompt of the agent version of the run. A worker gets it when it claims the run;
 * whoever requests a run leaves it null.
 */
public record AgentTask(
        WorkItemId workItemId,
        String stage,
        String agentRole,
        String repository,
        String instructions,
        String prompt) {

    /** A task as it is requested. */
    public AgentTask(WorkItemId workItemId, String stage, String agentRole, String repository, String instructions) {
        this(workItemId, stage, agentRole, repository, instructions, null);
    }
}
