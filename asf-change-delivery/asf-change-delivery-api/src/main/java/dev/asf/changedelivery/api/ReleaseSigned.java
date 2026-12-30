package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/** The last required signature was given. */
public record ReleaseSigned(String project, int number, String version, String digest)
        implements DomainEvent {}
