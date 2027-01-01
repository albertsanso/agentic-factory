package dev.asf.governance.core.domain.port;

import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/** Every write also publishes the events that the sample recorded, in the same transaction. */
public interface MergeSampleRepository {

    /** Stores a new sample, unless the work item has one. */
    void insertIfAbsent(MergeSample sample);

    Optional<MergeSample> find(WorkItemId workItemId);

    /** Those of these work items that have one, in one lookup. */
    List<MergeSample> findAll(Collection<WorkItemId> workItemIds);

    /** Those that wait for a review, the longest waiting first. */
    List<MergeSample> findWaiting();

    int countWaiting(String project);

    /**
     * Loads, changes and stores the sample in one transaction, holding a lock on it. Returns false if the work item
     * has none.
     */
    boolean update(WorkItemId workItemId, Consumer<MergeSample> change);
}
