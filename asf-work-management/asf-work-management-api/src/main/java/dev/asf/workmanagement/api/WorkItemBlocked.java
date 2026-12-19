package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/**
 * A work item is blocked and needs a person. {@code reason} is where it got stuck: {@code stage},
 * {@code delivery} or {@code checks}. The words of why are on the work item.
 */
public record WorkItemBlocked(WorkItemId workItemId, String repository, String reason) implements DomainEvent {}
