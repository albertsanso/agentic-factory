package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Every write also publishes the events that the change set recorded, in the same transaction. */
public interface ChangeSetRepository {

    /**
     * Runs {@code work}, which can take long, while no other call of this method for the same work item runs, in
     * this or in another process. The row of the change set is not locked meanwhile, so that a cancel is not held
     * up.
     */
    <T> T exclusively(WorkItemId workItemId, Supplier<T> work);

    Optional<ChangeSet> find(WorkItemId workItemId);

    /** Stores the change set unless its work item has one, and returns the one that is stored. */
    ChangeSet insertIfAbsent(ChangeSet changeSet);

    /** Loads, changes and stores the change set in one transaction, holding a lock on its row. */
    boolean update(WorkItemId workItemId, Consumer<ChangeSet> change);
}
