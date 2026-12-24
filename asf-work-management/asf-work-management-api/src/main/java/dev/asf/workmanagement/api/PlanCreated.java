package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/** The tasks of a plan, which the run {@code runId} wrote, are about to start. {@code tasks} is their number. */
public record PlanCreated(WorkItemId workItemId, RunId runId, int tasks) implements DomainEvent {}
