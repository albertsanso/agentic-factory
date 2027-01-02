package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.domain.model.Deployment;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Deployments are only added; a release can claim one later. */
public interface DeploymentRepository {

    /**
     * Stores it with what it publishes. False, and nothing is published, if it is there already: one with the same ID of
     * the platform, or a reported one of the same repository, environment and time with the same release or, while none
     * claims it, the same commit.
     */
    boolean add(Deployment deployment);

    /** Stores the release that claims it, with what that publishes. False if it was claimed meanwhile. */
    boolean claim(Deployment deployment);

    /** Those of one release, the earliest first. */
    List<Deployment> of(String project, int number);

    /** Those of a commit that no release claims, the earliest first. */
    List<Deployment> unclaimed(String repository, String commit);

    Optional<Deployment> find(UUID id);

    /** The last one to the same environment of the same repository before it. */
    Optional<Deployment> before(Deployment deployment);

    /** The last ones to an environment of a repository up to {@code until}, the newest first. */
    default List<Deployment> latest(String repository, String environment, Instant until, int limit) {
        throw new UnsupportedOperationException();
    }

    /** Stores only what it publishes. */
    void publish(Deployment deployment);

    /** The platform's IDs of those that are recorded for a repository. */
    Set<Long> platformIds(String repository);
}
