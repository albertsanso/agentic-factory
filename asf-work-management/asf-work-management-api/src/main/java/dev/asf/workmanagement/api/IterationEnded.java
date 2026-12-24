package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;

/** An iteration went into review. {@code actor} is null if its time was over. */
public record IterationEnded(
        String project, int iteration, String actor)
        implements DomainEvent {}
