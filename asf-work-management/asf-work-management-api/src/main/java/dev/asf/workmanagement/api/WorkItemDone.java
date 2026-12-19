package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import java.time.Instant;

/** A work item is done. {@code receivedAt} is when its intent arrived. */
public record WorkItemDone(WorkItemId workItemId, String repository, WorkflowRef workflow, Instant receivedAt)
        implements DomainEvent {}
