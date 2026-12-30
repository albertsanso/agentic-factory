package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/** A person changed the notes or the commits of a draft. */
public record ReleaseChanged(String project, int number, String version, String actor)
        implements DomainEvent {}
