package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/** The sign-off of a release opened. */
public record ReleaseSubmitted(String project, int number, String version, String digest, String actor)
        implements DomainEvent {}
