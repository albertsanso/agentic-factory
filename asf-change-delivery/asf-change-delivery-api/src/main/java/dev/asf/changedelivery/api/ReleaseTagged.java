package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/** The signed commit of one repository of a release has its tag. */
public record ReleaseTagged(String project, int number, String version, String digest, String repository)
        implements DomainEvent {}
