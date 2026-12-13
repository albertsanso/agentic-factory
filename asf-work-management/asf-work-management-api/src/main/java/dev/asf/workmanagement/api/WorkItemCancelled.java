package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

public record WorkItemCancelled(WorkItemId workItemId) implements DomainEvent {}
