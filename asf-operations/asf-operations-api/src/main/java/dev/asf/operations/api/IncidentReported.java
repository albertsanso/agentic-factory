package dev.asf.operations.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/** The report of an analysis is on its incident: the work is done. */
public record IncidentReported(UUID incidentId, WorkItemId workItemId, RunId runId) implements DomainEvent {}
