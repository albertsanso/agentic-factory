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

    /**
     * Queues a run that proposes the scope of an iteration or drafts release notes: {@code task.workItemId()} names the proposal, and no
     * repository is involved. The agent has the released version of its role. It ends with {@code ProposalEnded}.
     * Requesting the same run ID again has no effect.
     *
     * @throws IllegalStateException if the role has no released version
     */
    default void requestProposal(RunId runId, AgentTask task) {
        throw new UnsupportedOperationException();
    }

    /**
     * Asks for the changes of the ended run {@code runId}, which worked on {@code task} of a plan, to be merged into the
     * change of the work item. It ends with {@code TaskMerged}, {@code TaskMergeConflict} or {@code TaskMergeFailed}.
     * Request one merge of a work item at a time. Requesting the same {@code mergeId} again has no effect.
     */
    default void requestMerge(
            UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId, String repository) {
        throw new UnsupportedOperationException();
    }

    /** Cancels every run and merge of the work item that has not ended. Repeating it has no effect. */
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
