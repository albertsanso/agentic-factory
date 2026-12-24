package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/** All tasks of the plan are part of the change of the work item, which waits for {@code runId}: no run, but one pass through the stage. */
public record TasksFinished(WorkItemId workItemId, String stage, RunId runId) implements DomainEvent {}
