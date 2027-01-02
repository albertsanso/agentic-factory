package dev.asf.operations.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

public record IncidentClosed(UUID incidentId, String repository, String person) implements DomainEvent {}
