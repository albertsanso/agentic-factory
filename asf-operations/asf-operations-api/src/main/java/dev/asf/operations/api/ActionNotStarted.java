package dev.asf.operations.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/** An agreed action failed to start ({@code FAILED}), or nobody knows whether it did ({@code UNKNOWN}). */
public record ActionNotStarted(UUID incidentId, String repository, String action, String state)
        implements DomainEvent {}
