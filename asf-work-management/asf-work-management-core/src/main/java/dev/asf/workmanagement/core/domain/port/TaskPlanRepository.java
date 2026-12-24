package dev.asf.workmanagement.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.TaskPlan;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import java.util.Optional;

public interface TaskPlanRepository {

    Optional<TaskPlan> find(WorkItemId id);

    /**
     * Changes the plan of a work item, and the work item with it, in one transaction that locks the work item first: a
     * person who pauses or cancels the work comes either before or after it. Publishes the events of both. Returns false
     * if there is no such work item.
     */
    boolean update(WorkItemId id, Change change);

    @FunctionalInterface
    interface Change {

        /** {@code plan} is null if there is none. Returns the plan to store, or null for none. */
        TaskPlan apply(WorkItem workItem, TaskPlan plan);
    }
}
