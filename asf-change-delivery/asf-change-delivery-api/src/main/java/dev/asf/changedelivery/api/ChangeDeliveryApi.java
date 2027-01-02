package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Used by the orchestrator, and by work management when a review is requested. */
public interface ChangeDeliveryApi {

    /** Whether work on {@code repository} ends with a pull request. Repositories without one end with the patch. */
    boolean delivers(String repository);

    /** Whether the settings of {@code repository} name the checks of a pull request that count. */
    default boolean namesChecks(String repository) {
        throw new UnsupportedOperationException();
    }

    /**
     * The work item was cancelled. Closes its pull request and deletes its branch, if it has any. Repeating it
     * has no further effect.
     */
    void withdraw(WorkItemId workItemId);

    /**
     * The logins of those who authored or committed the commits that people pushed to the branch of the work item,
     * and the names of those that the platform could not link to an account. Empty if only the factory wrote it.
     */
    List<String> authors(WorkItemId workItemId);

    /**
     * The work item that a commit belongs to: its pull request was merged with it, or the factory pushed it for it.
     * Takes the full SHA. Empty for any other commit, also one that people pushed to the branch.
     */
    Optional<WorkItemId> findByCommit(String commit);

    /** Whether the pull request {@code number} of {@code repository} can be reviewed. */
    Reviewability reviewability(String repository, int number);

    /**
     * Records the review that the work item {@code workItemId} performs, in the transaction of the caller. Returns
     * the work item of another review of the pull request that has not ended, in which case nothing is recorded.
     */
    Optional<WorkItemId> openReview(WorkItemId workItemId, String repository, int number, String url);

    /** The review that a work item performs; empty for one that changes something. */
    Optional<ReviewView> review(WorkItemId workItemId);

    /** Whether the failed build of the pull request {@code number} of {@code repository} can be diagnosed. */
    default Diagnosability diagnosability(String repository, int number) {
        throw new UnsupportedOperationException();
    }

    /**
     * Records the diagnosis that a work item performs, in the transaction of the caller. Returns the work item of
     * another diagnosis of the same that has not ended, in which case nothing is recorded.
     */
    default Optional<WorkItemId> openDiagnosis(DiagnosisOpening opening) {
        throw new UnsupportedOperationException();
    }

    /** The failed build that a work item diagnoses, once it is read; empty for any other work item. */
    default Optional<DiagnosisView> diagnosis(WorkItemId workItemId) {
        return Optional.empty();
    }

    /**
     * How the pull request of each of these work items ended, in one lookup. A work item whose delivery was never
     * requested is missing.
     */
    Map<WorkItemId, PullRequestOutcome> outcomes(Collection<WorkItemId> workItemIds);

    /** Empty before delivery was requested. */
    Optional<PullRequestView> find(WorkItemId workItemId);

    /** The head of the branch of the open pull request as last seen, or empty without one. */
    /**
     * The deployments to production of a repository since {@code since} and up to {@code until}, the newest first.
     * If there is none in that time, the last one before it; empty if the repository never had one.
     */
    default List<RecentDeployment> productionDeployments(String repository, Instant since, Instant until) {
        throw new UnsupportedOperationException();
    }

    default Optional<BranchHead> branchHead(WorkItemId workItemId) {
        throw new UnsupportedOperationException();
    }

    /**
     * What the branch of the open pull request holds, or empty without one. It reads from the platform, so it takes
     * time and can fail, and stores nothing.
     */
    default Optional<BranchChange> branchChange(WorkItemId workItemId) {
        throw new UnsupportedOperationException();
    }
}
