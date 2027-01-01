package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.platform.kernel.WorkItemId;

/**
 * How far the pull request of a work item came, without loading its change set. {@code peopleCommitted} is null if it
 * is not known.
 */
public record PullRequestEnd(
        WorkItemId workItemId,
        ChangeSetStatus status,
        String url,
        boolean returnedByReview,
        Boolean peopleCommitted,
        boolean automatic) {

    /**
     * {@code recorded} is what was found out at the merge, null if that failed or the merge is from before it was
     * recorded. Then known authors, those up to the last feedback, still tell that people committed.
     */
    public static PullRequestEnd of(
            WorkItemId workItemId,
            ChangeSetStatus status,
            String url,
            boolean returnedByReview,
            Boolean recorded,
            boolean knownAuthors,
            boolean automatic) {
        Boolean committed = null;
        if (status == ChangeSetStatus.MERGED) {
            committed = recorded == null && knownAuthors ? Boolean.TRUE : recorded;
        }
        return new PullRequestEnd(workItemId, status, url, returnedByReview, committed, automatic);
    }
}
