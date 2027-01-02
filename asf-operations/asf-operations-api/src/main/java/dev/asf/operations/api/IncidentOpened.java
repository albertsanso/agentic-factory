package dev.asf.operations.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/** An incident is recorded: what was deployed lately is to be read and its analysis prepared. */
public record IncidentOpened(UUID incidentId, String repository) implements DomainEvent {}
