package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;

/** Somebody began to plan an iteration. {@code actor} is null if carrying over opened the plan. */
public record IterationPlanned(
        String project, int iteration, String actor)
        implements DomainEvent {}
