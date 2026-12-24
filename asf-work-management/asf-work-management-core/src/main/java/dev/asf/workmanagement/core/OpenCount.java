package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;

/** How many open work items have this status and stage and follow this version. {@code stage} is null before the first. */
public record OpenCount(WorkItemStatus status, String stage, WorkflowRef workflow, int count) {}
