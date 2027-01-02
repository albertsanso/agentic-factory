package dev.asf.operations.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/** A person started work from the report of an incident. */
public record HotfixStarted(UUID incidentId, WorkItemId workItemId, String repository, String person)
        implements DomainEvent {}
