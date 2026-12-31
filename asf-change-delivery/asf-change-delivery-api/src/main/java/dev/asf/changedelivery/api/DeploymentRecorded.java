package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/**
 * A commit of a release was deployed to an environment. {@code actor} is the person or pipeline that reported it, and
 * null for one that the platform knows; {@code digest} is null for a release that was not submitted.
 */
public record DeploymentRecorded(
        String project, int number, String version, String digest, String repository, String environment,
        String actor)
        implements DomainEvent {}
