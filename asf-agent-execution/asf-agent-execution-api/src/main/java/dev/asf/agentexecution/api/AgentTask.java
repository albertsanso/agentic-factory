package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/**
 * {@code prompt} is the system prompt of the agent version of the run. A worker gets it when it claims the run;
 * whoever requests a run leaves it null.
 *
 * <p>{@code task} is the ID of the task of a plan that the run works on, or null for a run of the whole stage.
 * {@code merge} is the merge whose conflict the run resolves, or null. The changes of a run with a task are not those of
 * the work item until they are merged ({@link RunApi#requestMerge}).
 */
public record AgentTask(
        WorkItemId workItemId,
        String stage,
        String agentRole,
        String repository,
        String instructions,
        String prompt,
        String task,
        UUID merge) {

    public AgentTask(
            WorkItemId workItemId,
            String stage,
            String agentRole,
            String repository,
            String instructions,
            String prompt) {
        this(workItemId, stage, agentRole, repository, instructions, prompt, null, null);
    }

    /** A task as it is requested. */
    public AgentTask(WorkItemId workItemId, String stage, String agentRole, String repository, String instructions) {
        this(workItemId, stage, agentRole, repository, instructions, null);
    }
}
