package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** People closed the pull request of the work item without merging it. */
public record PullRequestClosed(WorkItemId workItemId) implements DomainEvent {}
