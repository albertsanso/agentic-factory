package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/** A person cancelled a release. */
public record ReleaseCancelled(String project, int number, String version, String actor)
        implements DomainEvent {}
