package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.SignOff;
import java.util.List;

/**
 * What the provenance of a work item says of releases. {@code releases} says whether the project has any; {@code number}
 * is null if no release holds the work item.
 */
public record ReleaseRecord(
        boolean releases,
        Integer number,
        String version,
        ReleaseState state,
        String digest,
        List<SignOff> decisions,
        List<Deployed> deployments) {

    /** Of the repository of the work item. {@code reportedBy} is null for one that the platform knows. */
    public record Deployed(String environment, java.time.Instant at, String reportedBy) {}
}
