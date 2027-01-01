package dev.asf.workmanagement.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** When the work of each work item first reached production, and in which release. */
public interface ProductionRepository {

    /**
     * Keeps the earliest time, and the version of the first release that is said: {@code version} is null for work that
     * no release holds.
     */
    void record(Collection<WorkItemId> workItems, String version, Instant deployedAt);

    /** Those that first reached production from {@code from} and before {@code until}. */
    List<Produced> deployed(Instant from, Instant until);

    record Produced(WorkItemId workItemId, Instant deployedAt) {}
}
