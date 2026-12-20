package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** People merged the pull request of the work item. */
public record PullRequestMerged(WorkItemId workItemId, String mergeCommit, String mergedBy) implements DomainEvent {}
