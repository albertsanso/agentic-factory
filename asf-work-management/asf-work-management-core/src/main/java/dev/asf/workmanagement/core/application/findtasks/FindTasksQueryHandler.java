package dev.asf.workmanagement.core.application.findtasks;

import dev.asf.workmanagement.core.TaskDetails;
import dev.asf.workmanagement.core.domain.port.TaskPlanRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindTasksQueryHandler extends DomainQueryHandler<FindTasksQuery, List<TaskDetails>> {

    private final WorkItemRepository workItems;
    private final TaskPlanRepository plans;

    public FindTasksQueryHandler(WorkItemRepository workItems, TaskPlanRepository plans) {
        this.workItems = workItems;
        this.plans = plans;
    }

    @Override
    public DomainQueryResponse<List<TaskDetails>> handle(FindTasksQuery query) {
        var id = query.workItemId();
        if (workItems.find(id).isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        return DomainQueryResponse.sucessResponse(plans.find(id)
                .map(plan -> plan.tasks().stream()
                        .map(task -> new TaskDetails(task, plan.progress(task.id())))
                        .toList())
                .orElse(List.of()));
    }
}
