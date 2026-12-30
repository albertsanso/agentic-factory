package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/** A person returned a release that waited for its sign-off to a draft. */
public record ReleaseTakenBack(String project, int number, String version, String actor)
        implements DomainEvent {}
