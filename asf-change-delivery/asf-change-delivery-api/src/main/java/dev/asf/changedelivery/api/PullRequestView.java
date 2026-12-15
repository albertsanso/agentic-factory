package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;

/**
 * The delivery of the change of a work item. {@code number} and {@code url} are null until the pull request is
 * open, and for an empty change; {@code commit} until the branch is pushed, and then the head that the factory last
 * saw; {@code reason} unless the delivery failed; {@code mergeCommit} unless people merged the pull request;
 * {@code checkedAt} until it was looked at on the platform. {@code feedback} holds what was returned to the agents.
 */
public record PullRequestView(
        WorkItemId workItemId,
        DeliveryStatus status,
        Integer number,
        String url,
        String branch,
        String commit,
        String reason,
        String mergeCommit,
        Instant checkedAt,
        List<Feedback> feedback) {

    public PullRequestView(
            WorkItemId workItemId,
            DeliveryStatus status,
            Integer number,
            String url,
            String branch,
            String commit,
            String reason) {
        this(workItemId, status, number, url, branch, commit, reason, null, null, List.of());
    }

    /** {@code summary} is the start of the text that the agents got. */
    public record Feedback(List<FeedbackKind> kinds, Instant at, String summary, boolean countsAsRound) {}
}
