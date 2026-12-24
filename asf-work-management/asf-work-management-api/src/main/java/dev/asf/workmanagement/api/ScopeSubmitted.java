package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;

/** A scope waits for approval, or a {@code change} of the scope of an active iteration, which is null for a scope. */
public record ScopeSubmitted(
        String project, int iteration, Integer change, String digest, String actor)
        implements DomainEvent {}
