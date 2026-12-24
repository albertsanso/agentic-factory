package dev.asf.workmanagement.core.domain.model;

import java.time.Instant;

/** What a person decided for one approver role. {@code comment} is null for an approval without one. */
public record ScopeDecision(String role, String person, boolean approved, String comment, Instant decidedAt) {}
