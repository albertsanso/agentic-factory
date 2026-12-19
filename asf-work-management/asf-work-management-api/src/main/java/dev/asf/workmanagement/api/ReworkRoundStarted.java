package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;

/**
 * Work returned to an earlier stage. {@code cause} is {@code defects}, {@code requested_changes}, {@code review},
 * {@code checks} or {@code conflict}.
 */
public record ReworkRoundStarted(WorkItemId workItemId, String repository, WorkflowRef workflow, String cause)
        implements DomainEvent {}
