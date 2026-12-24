package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;

/** Somebody started the work of a requirement by itself, outside any iteration. */
public record RequirementStarted(String project, int number, int version, String actor)
        implements DomainEvent {}
