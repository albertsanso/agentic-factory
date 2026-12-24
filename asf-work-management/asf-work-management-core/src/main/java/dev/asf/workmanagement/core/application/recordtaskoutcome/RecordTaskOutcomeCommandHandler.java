package dev.asf.workmanagement.core.application.recordtaskoutcome;

import dev.asf.workmanagement.core.TaskPlans;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RecordTaskOutcomeCommandHandler extends DomainCommandHandler<RecordTaskOutcomeCommand> {

    private final TaskPlans plans;

    public RecordTaskOutcomeCommandHandler(TaskPlans plans) {
        this.plans = plans;
    }

    @Override
    public DomainCommandResponse handle(RecordTaskOutcomeCommand command) {
        return DomainCommandResponse.successResponse(plans.change(command.workItemId(), (_, plan) -> {
            if (plan != null) {
                plan.record(command.task(), command.outcome());
            }
            return plan;
        }));
    }
}
