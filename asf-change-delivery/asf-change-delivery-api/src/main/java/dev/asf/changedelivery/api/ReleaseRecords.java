package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Read-only, for the provenance of a change: the release that holds a work item. */
public interface ReleaseRecords {

    /**
     * The release of this work item of this project that was not cancelled. Empty if none holds it, which for a project
     * without releases is all there is to say.
     */
    Optional<WorkItemRelease> of(String project, WorkItemId workItemId);

    /** Whether the project releases: its workflow says so, or it has released before. */
    boolean releases(String project);

    /** {@code digest} and {@code decisions} are those of the submission, and empty before the sign-off opened. */
    record WorkItemRelease(
            int number, String version, String state, String digest, List<Decision> decisions,
            List<Deployment> deployments) {

        public WorkItemRelease {
            decisions = List.copyOf(decisions);
            deployments = List.copyOf(deployments);
        }
    }

    record Decision(String role, String person, boolean approved, Instant decidedAt, boolean signed) {}

    /** Of the repository of the work item. {@code reportedBy} is null for one that the platform knows. */
    record Deployment(String environment, Instant at, String reportedBy) {}
}
