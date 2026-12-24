package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;

/** Somebody wrote a version of a requirement; version 1 is the requirement itself. */
public record RequirementWritten(String project, int number, int version, String actor)
        implements DomainEvent {}
