package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;
import java.util.function.Predicate;

/** Every write also publishes the events that the review recorded, in the same transaction. */
public interface ReviewRepository {

    Optional<PullRequestReview> find(WorkItemId workItemId);

    /**
     * Stores a new review unless the pull request has one that has not ended: then nothing is stored, and the
     * answer is the work item of the other one. Two calls at the same time cannot both store one. Joins the
     * transaction of the caller, if there is one.
     */
    Optional<WorkItemId> insertUnlessInProgress(PullRequestReview review);

    /** The work item of the review of this pull request that has not ended. */
    Optional<WorkItemId> findInProgress(String github, int number);

    /** The latest posted review of this pull request. */
    Optional<PullRequestReview> findLastPosted(String github, int number);

    /**
     * Loads, changes and stores the review in one transaction, holding a lock on its row. If {@code change} returns
     * false, nothing is kept; if it returns true, {@code alongside} runs in the same transaction: if it fails,
     * neither is kept.
     */
    boolean update(WorkItemId workItemId, Predicate<PullRequestReview> change, Runnable alongside);
}
