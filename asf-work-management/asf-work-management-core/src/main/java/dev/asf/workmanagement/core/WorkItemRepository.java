package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;
import java.util.function.UnaryOperator;

public interface WorkItemRepository {

    /** Stores the intent, its work item and the event in one transaction. */
    void create(Intent intent, WorkItem workItem, DomainEvent event);

    Optional<WorkItem> find(WorkItemId id);

    /** Loads, changes and stores the work item in one transaction, holding a lock on it. */
    void update(WorkItemId id, UnaryOperator<WorkItem> change);
}
