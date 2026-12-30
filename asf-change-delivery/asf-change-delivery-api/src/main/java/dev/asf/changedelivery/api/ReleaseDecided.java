package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/** An approver approved or refused a release. */
public record ReleaseDecided(String project, int number, String version, String digest, String actor, String role, boolean approved, boolean signed)
        implements DomainEvent {}
