package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;

/**
 * Transitions are idempotent: repeating one leaves the work item unchanged. Each names the run whose outcome
 * caused it, and one that arrives late, for a run the work item no longer waits for, is ignored.
 */
public interface WorkItemApi {

    Optional<WorkItemView> find(WorkItemId id);

    /**
     * Starts {@code stage} with the run {@code runId}, after the run {@code after}, which is null for the first
     * stage. Returns whether that run may be requested: not if the work item is paused or cancelled, or waits
     * for another run.
     */
    boolean enterStage(WorkItemId id, String stage, RunId runId, RunId after);

    /**
     * As {@link #enterStage}, for the return to the earlier stage {@code stage} because the run {@code after}
     * found defects. It counts one rework round when the work item accepts {@code runId}.
     */
    boolean rework(WorkItemId id, String stage, RunId runId, RunId after);

    /**
     * The stage that succeeded with the run {@code runId} waits for people. Returns whether its gate may open:
     * not if the work item has ended, is blocked or waits for another run. A paused one stays paused.
     */
    boolean awaitApproval(WorkItemId id, RunId runId);

    /**
     * As {@link #enterStage}, for the return to {@code stage} because a person asked for changes. When the work
     * item accepts {@code runId}, it keeps {@code comment} for every later run and counts rework rounds anew.
     */
    boolean requestChanges(WorkItemId id, String stage, RunId runId, RunId after, String comment);

    void complete(WorkItemId id, RunId runId);

    void block(WorkItemId id, RunId runId, String reason);
}
