package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.WorkItemId;

/**
 * The delivery of the change of a work item. {@code number} and {@code url} are null until the pull request is
 * open, and for an empty change; {@code commit} until the branch is pushed; {@code reason} unless the delivery
 * failed.
 */
public record PullRequestView(
        WorkItemId workItemId,
        DeliveryStatus status,
        Integer number,
        String url,
        String branch,
        String commit,
        String reason) {}
