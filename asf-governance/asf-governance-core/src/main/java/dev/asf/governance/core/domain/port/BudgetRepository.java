package dev.asf.governance.core.domain.port;

import dev.asf.governance.core.domain.model.Budget;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;
import java.util.function.Consumer;

public interface BudgetRepository {

    Optional<Budget> find(WorkItemId workItemId);

    /** Does nothing if the work item has a budget already. */
    void insertIfAbsent(Budget budget);

    /**
     * Loads, changes and stores a budget in one transaction, holding a lock on it, and publishes the events that it
     * recorded in the same transaction. Returns false if the work item has none.
     */
    boolean update(WorkItemId workItemId, Consumer<Budget> change);
}
