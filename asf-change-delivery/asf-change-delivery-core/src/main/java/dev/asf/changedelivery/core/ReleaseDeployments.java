package dev.asf.changedelivery.core;

import java.time.Instant;
import java.util.List;

/**
 * The deployments of a release, the earliest first, and the repositories that name a production environment and are not
 * in it yet.
 */
public record ReleaseDeployments(List<Deployed> deployments, List<String> awaiting) {

    public ReleaseDeployments {
        deployments = List.copyOf(deployments);
        awaiting = List.copyOf(awaiting);
    }

    /**
     * {@code reportedBy} is null for one that the platform knows. {@code beforeSignOff} marks one to production that
     * happened before the last signature.
     */
    public record Deployed(
            String repository, String environment, Instant at, String url, String reportedBy, boolean production,
            boolean beforeSignOff) {}
}
