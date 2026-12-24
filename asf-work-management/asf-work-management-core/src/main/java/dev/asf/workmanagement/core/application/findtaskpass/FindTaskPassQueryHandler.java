package dev.asf.workmanagement.core.application.findtaskpass;

import dev.asf.workmanagement.core.domain.port.TaskPlanRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindTaskPassQueryHandler extends DomainQueryHandler<FindTaskPassQuery, Boolean> {

    private final TaskPlanRepository plans;

    public FindTaskPassQueryHandler(TaskPlanRepository plans) {
        this.plans = plans;
    }

    @Override
    public DomainQueryResponse<Boolean> handle(FindTaskPassQuery query) {
        return DomainQueryResponse.sucessResponse(plans.find(query.workItemId())
                .map(plan -> plan.pass().equals(query.pass()) || plan.hasOpenTasks())
                .orElse(true));
    }
}
