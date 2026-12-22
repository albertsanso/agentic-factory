package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** The pull request of a review is the starting point of its runs: the first stage can start. */
public record PullRequestImported(WorkItemId workItemId) implements DomainEvent {}
