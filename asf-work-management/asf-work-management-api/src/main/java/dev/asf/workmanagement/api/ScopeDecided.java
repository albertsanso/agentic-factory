package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;

/** Somebody approved or refused a scope, or a {@code change} of one, for an approver role. */
public record ScopeDecided(
        String project, int iteration, Integer change, boolean approved, String role, String digest, String actor)
        implements DomainEvent {}
