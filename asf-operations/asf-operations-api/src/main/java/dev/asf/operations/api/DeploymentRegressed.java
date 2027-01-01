package dev.asf.operations.api;

import dev.asf.platform.kernel.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** The telemetry was worse after a deployment to production than before it. */
public record DeploymentRegressed(UUID checkId, String repository, String commit, Instant deployedAt)
        implements DomainEvent {}
