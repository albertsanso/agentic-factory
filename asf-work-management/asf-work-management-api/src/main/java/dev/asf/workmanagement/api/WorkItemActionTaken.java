package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** A person answered, retried, cancelled, paused or resumed a work item, and it took effect. {@code action} is one of those, in capitals. */
public record WorkItemActionTaken(WorkItemId workItemId, String action, String actor) implements DomainEvent {}
