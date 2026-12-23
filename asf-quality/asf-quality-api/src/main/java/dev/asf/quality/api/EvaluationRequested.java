package dev.asf.quality.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/** A person asked for an evaluation of a version, or to continue one. */
public record EvaluationRequested(UUID evaluationId, String role, String version, String actor)
        implements DomainEvent {}
