package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.domain.model.Deployment;
import java.util.List;
import java.util.Set;

/** Deployments are only added. */
public interface DeploymentRepository {

    /**
     * Stores it with what it publishes. False, and nothing is published, if it is there already: one with the same ID of
     * the platform, or a reported one of the same release, repository, environment and time.
     */
    boolean add(Deployment deployment);

    /** Those of one release, the earliest first. */
    List<Deployment> of(String project, int number);

    /** The platform's IDs of those that are recorded for a repository. */
    Set<Long> platformIds(String repository);
}
