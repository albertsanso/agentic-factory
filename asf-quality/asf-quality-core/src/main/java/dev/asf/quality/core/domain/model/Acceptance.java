package dev.asf.quality.core.domain.model;

import java.time.Instant;

/** Who accepted a finding as a false positive, and why. */
public record Acceptance(String by, String reason, Instant at) {}
