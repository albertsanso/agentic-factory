package dev.asf.quality.core;

import java.util.UUID;

/** A trial that was claimed to be graded. */
public record TrialClaim(UUID evaluationId, UUID run) {}
