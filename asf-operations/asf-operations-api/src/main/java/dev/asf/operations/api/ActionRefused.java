package dev.asf.operations.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/** A report named an action that no approved runbook of the repository has. */
public record ActionRefused(UUID incidentId, String repository, String action) implements DomainEvent {}
