package dev.asf.governance.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** The reviews of changes that were merged without a person, for figures and the overview of work. */
public interface MergeSamples {

    /** In one lookup. A work item whose change the factory did not merge is missing. */
    Map<WorkItemId, MergeReview> of(Collection<WorkItemId> workItemIds);

    /** The reviews that wait and that this user can give, the longest waiting first. */
    List<Pending> waitingFor(String user);

    record Pending(WorkItemId workItemId, Instant since) {}
}
