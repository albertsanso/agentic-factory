package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;

/** A version of a requirement was split into work items. {@code actor} is null if an agent did it. */
public record RequirementSplit(String project, int number, int version, int slices, String actor)
        implements DomainEvent {}
