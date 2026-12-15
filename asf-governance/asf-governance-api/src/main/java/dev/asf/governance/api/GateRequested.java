package dev.asf.governance.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/** A gate opened, and people must decide about it. */
public record GateRequested(UUID gateId, WorkItemId workItemId, String stage) implements DomainEvent {}
