package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.MergeState;
import dev.asf.changedelivery.core.domain.model.FeedbackKind;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;

/** What a query answers: see {@code PullRequestView}. */
public record PullRequestDetails(
        WorkItemId workItemId,
        ChangeSetStatus status,
        Integer number,
        String url,
        String branch,
        String commit,
        String reason,
        String mergeCommit,
        Instant checkedAt,
        List<Feedback> feedback,
        List<BuildDetails> builds,
        MergeState merging) {

    /** {@code summary} is the start of the text that the agents got. */
    public record Feedback(List<FeedbackKind> kinds, Instant at, String summary, boolean countsAsRound) {}

    private static final int SUMMARY_CHARS = 500;

    /** {@code builds} are the failed builds of its commits. */
    public static PullRequestDetails from(ChangeSet changeSet, List<BuildDetails> builds) {
        var follow = changeSet.follow();
        return new PullRequestDetails(
                changeSet.workItemId(),
                changeSet.status(),
                changeSet.number(),
                changeSet.url(),
                changeSet.branch(),
                changeSet.commit(),
                changeSet.reason(),
                follow.mergeCommit(),
                follow.checkedAt(),
                follow.feedback().stream()
                        .map(f -> new Feedback(
                                f.kinds(),
                                f.at(),
                                f.text().length() <= SUMMARY_CHARS ? f.text() : f.text().substring(0, SUMMARY_CHARS),
                                f.countsAsRound()))
                        .toList(),
                builds,
                changeSet.merging());
    }
}
