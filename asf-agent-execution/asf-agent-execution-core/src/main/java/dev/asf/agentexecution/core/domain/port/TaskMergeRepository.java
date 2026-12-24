package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** As with runs, each update is one transaction that holds a lock on the merge and publishes its events. */
public interface TaskMergeRepository {

    void insertIfAbsent(TaskMerge merge);

    Optional<TaskMerge> find(UUID id);

    /** Updates the merge that has been due for longest and that nobody else is updating. */
    Optional<TaskMerge> updateNextDue(Instant now, Consumer<TaskMerge> change);

    /**
     * Returns what {@code change} returns, or false if there is no such merge. What {@code change} stores belongs to the
     * same transaction.
     */
    boolean update(UUID id, Predicate<TaskMerge> change);

    /** Updates every pending merge of a work item, waiting for those that somebody else is updating. */
    void updatePending(WorkItemId workItemId, Consumer<TaskMerge> change);
}
