package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** The failed build of a diagnosis is read and its code imported: the agent can start. */
public record DiagnosisPrepared(WorkItemId workItemId) implements DomainEvent {}
