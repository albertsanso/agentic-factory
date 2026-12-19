package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import java.time.Instant;

/**
 * A work item was cancelled. {@code receivedAt} is when its intent arrived. All but the ID are null in an event
 * that an older release recorded.
 */
public record WorkItemCancelled(WorkItemId workItemId, String repository, WorkflowRef workflow, Instant receivedAt)
        implements DomainEvent {}
