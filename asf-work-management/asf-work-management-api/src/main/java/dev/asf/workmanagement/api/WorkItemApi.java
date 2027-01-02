package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;

/**
 * Transitions are idempotent: repeating one leaves the work item unchanged. Each names the run whose outcome
 * caused it, and one that arrives late, for a run the work item no longer waits for, is ignored.
 */
public interface WorkItemApi {

    Optional<WorkItemView> find(WorkItemId id);

    /** The brief of the campaign of a work item; empty for work that belongs to none. */
    default Optional<BriefView> brief(WorkItemId id) {
        return Optional.empty();
    }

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

    /**
     * The last stage, and its gate, passed with the run {@code runId}, and the change is to be delivered as a
     * pull request. Sets the work item in delivery and records {@code DeliveryRequested}. Returns false, and
     * records nothing, if the work item waits for another run, has ended, is blocked or is in delivery already.
     */
    boolean awaitDelivery(WorkItemId id, RunId runId);

    /**
     * The analysis of an incident waits for a decision about an action, also if it is blocked. Returns the run that
     * it waits for, which is {@code runId} if it waits for none, or empty if it has ended.
     */
    default Optional<RunId> awaitAction(WorkItemId id, RunId runId) {
        throw new UnsupportedOperationException();
    }

    void complete(WorkItemId id, RunId runId);

    /**
     * Blocks the work item, which waits for the run {@code runId}. {@code roundsUsedBy} are the agent roles that took
     * part in the rework rounds if these are used up, and empty for any other reason.
     */
    void block(WorkItemId id, RunId runId, String reason, List<String> roundsUsedBy);

    /**
     * The pull request of the run {@code runId} is open: the work item waits in review, for feedback that names
     * that run. Returns false, and changes nothing, if it waits for another run or is not in delivery.
     */
    boolean inReview(WorkItemId id, RunId runId);

    /**
     * As {@link #enterStage}, for the return to {@code stage} because feedback of {@code kind} arrived on the
     * pull request of the run {@code after}. Applies only in review. The work item keeps {@code text} for every
     * later run, and counts one rework round if {@code countsAsRound}; a review allows all rounds again.
     */
    boolean revise(
            WorkItemId id,
            String stage,
            RunId runId,
            RunId after,
            WorkItemView.Clarification.Kind kind,
            String text,
            boolean countsAsRound);

    /**
     * Feedback arrived on the pull request of the run {@code after}, but the rounds are used up: blocks the work
     * item at {@code stage}, which runs again with {@code text} on a retry. Applies only in review.
     * {@code roundsUsedBy} is that of {@link #block}.
     */
    void blockInReview(
            WorkItemId id,
            RunId after,
            String stage,
            String reason,
            WorkItemView.Clarification.Kind kind,
            String text,
            List<String> roundsUsedBy);

    /** People merged the pull request: the work item is done, whatever it was doing. */
    void merged(WorkItemId id);

    /** People closed the pull request without merging it: the work item is cancelled with {@code reason}. */
    void closed(WorkItemId id, String reason);
}
