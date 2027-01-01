package dev.asf.workmanagement.core;

import dev.asf.governance.api.MergeReview;
import dev.asf.workmanagement.core.IterationReport.Cost;
import java.time.Duration;
import java.time.Instant;

/**
 * A work item that has ended, with what other contexts know about its end. {@code done} is false if it was cancelled,
 * {@code returnedAtGate} says whether people asked for changes at a gate about the change, and {@code cost} is that of
 * all its runs.
 */
public record EndedChange(
        ChangeWork work, Instant endedAt, boolean done, boolean returnedAtGate, PullRequest pullRequest, Cost cost) {

    public enum Ending {
        MERGED,
        CLOSED,
        /** There was none, or people did not decide about it. */
        NONE
    }

    /**
     * {@code peopleCommitted} is null if it is not known. {@code review} is null unless the factory merged it, and then
     * what became of the review of that merge.
     */
    public record PullRequest(
            Ending ending, boolean returnedByReview, Boolean peopleCommitted, String url, MergeReview review) {

        public static final PullRequest NONE = new PullRequest(Ending.NONE, false, null, null);

        /** One that the factory did not merge. */
        public PullRequest(Ending ending, boolean returnedByReview, Boolean peopleCommitted, String url) {
            this(ending, returnedByReview, peopleCommitted, url, null);
        }
    }

    public boolean merged() {
        return done && pullRequest.ending() == Ending.MERGED;
    }

    /** People closed its pull request, which cancelled the work. */
    public boolean closed() {
        return !done && pullRequest.ending() == Ending.CLOSED;
    }

    public Duration leadTime() {
        return Duration.between(work.receivedAt(), endedAt);
    }
}
