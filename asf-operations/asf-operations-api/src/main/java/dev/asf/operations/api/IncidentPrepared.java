package dev.asf.operations.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/** The work item of an analysis is there with its code: the agent can start. */
public record IncidentPrepared(UUID incidentId, WorkItemId workItemId) implements DomainEvent {}
