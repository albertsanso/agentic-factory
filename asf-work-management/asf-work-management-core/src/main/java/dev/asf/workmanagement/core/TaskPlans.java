package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.TaskPlan;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.TaskPlanRepository;
import java.util.concurrent.atomic.AtomicReference;

/** Changes the plan of a work item and starts what can start then. Used only by the handlers. */
public class TaskPlans {

    private final TaskPlanRepository repository;

    public TaskPlans(TaskPlanRepository repository) {
        this.repository = repository;
    }

    /**
     * {@code change} gets the plan, or null, and returns what it is now. Nothing changes for work that has ended.
     *
     * @throws IllegalStateException if there is no such work item
     */
    public TaskRequests change(WorkItemId id, TaskPlanRepository.Change change) {
        var requests = new AtomicReference<>(TaskRequests.NONE);
        var found = repository.update(id, (workItem, stored) -> {
            if (workItem.status() == WorkItemStatus.CANCELLED || workItem.status() == WorkItemStatus.DONE) {
                return stored;
            }
            var plan = change.apply(workItem, stored);
            if (plan == null) {
                return null;
            }
            plan.advance(() -> workItem.mayStartTasks(plan.pass()));
            requests.set(TaskRequests.of(plan));
            return plan;
        });
        if (!found) {
            throw new IllegalStateException("Work item not found: " + id);
        }
        return requests.get();
    }
}
