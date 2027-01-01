package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/**
 * A commit reached the production environment of its repository, whether or not a release holds it. {@code actor} is
 * the person or pipeline that reported it, and null for a deployment that the platform knows.
 */
public record ProductionDeployed(
        UUID deploymentId, String repository, String commit, Instant deployedAt, String actor)
        implements DomainEvent {}
