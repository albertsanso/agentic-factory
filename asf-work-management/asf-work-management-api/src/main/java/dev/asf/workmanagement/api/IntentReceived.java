package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** {@code requester} is null in events that were stored before it existed. */
public record IntentReceived(WorkItemId workItemId, String requester) implements DomainEvent {}
