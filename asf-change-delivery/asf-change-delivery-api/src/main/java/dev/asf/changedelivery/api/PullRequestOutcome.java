package dev.asf.changedelivery.api;

/**
 * How the pull request of a work item ended. {@code returnedByReview} says whether a review of a person sent the work
 * back. {@code peopleCommitted} says whether a merged branch was changed by people, other than by merges of the base
 * branch, and is null if that is not known or it was not merged. {@code url} is null without a pull request, and
 * {@code automatic} says that the factory merged it.
 */
public record PullRequestOutcome(
        Ending ending, boolean returnedByReview, Boolean peopleCommitted, String url, boolean automatic) {

    /** One that the factory did not merge. */
    public PullRequestOutcome(Ending ending, boolean returnedByReview, Boolean peopleCommitted, String url) {
        this(ending, returnedByReview, peopleCommitted, url, false);
    }

    public enum Ending {
        MERGED,
        /** People closed it without merging it. */
        CLOSED,
        /** It is still open, was withdrawn by the factory, or there never was one. */
        NONE
    }
}
