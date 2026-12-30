package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/** A person prepared a release. */
public record ReleasePrepared(String project, int number, String version, String actor)
        implements DomainEvent {}
