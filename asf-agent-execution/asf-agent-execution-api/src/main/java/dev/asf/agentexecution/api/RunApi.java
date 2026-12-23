package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;
import java.util.UUID;

/** Used by the orchestrator to request runs. Agent workers use {@link RunQueue}. */
public interface RunApi {

    /** Queues a run. Requesting the same run ID again has no effect. */
    void request(RunId runId, AgentTask task);

    /**
     * Queues a run without a work item, for an evaluation: {@code task.workItemId()} names the trial. The agent has
     * the version asked for, whatever is released, and the sandbox starts at {@code baseCommit}. It ends with
     * {@code TrialEnded}. Requesting the same run ID again has no effect.
     */
    void requestTrial(RunId runId, AgentTask task, String version, String baseCommit);

    /** Cancels every run of the work item that has not ended. Repeating it has no effect. */
    void cancel(WorkItemId workItemId);

    /**
     * Makes {@code change} the starting point of the runs that follow, in place of the changes of the runs so far:
     * what a branch of people and factory holds when feedback sends the work back. Repeating an {@code importId}
     * stores nothing again.
     */
    void importChange(WorkItemId workItemId, UUID importId, CodeChange change);

    /** The newest changes, those of the last finished stage that had any or those that were imported, or empty. */
    Optional<CodeChange> changes(WorkItemId workItemId);
}
