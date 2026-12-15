package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/** The change of the work item, collected by the run {@code runId}, is to be delivered as a pull request. */
public record DeliveryRequested(WorkItemId workItemId, RunId runId) implements DomainEvent {}
