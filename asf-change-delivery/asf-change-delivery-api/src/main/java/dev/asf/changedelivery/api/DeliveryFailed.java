package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/** Delivery failed in a way that repeating it cannot fix. */
public record DeliveryFailed(WorkItemId workItemId, RunId runId, String reason) implements DomainEvent {}
