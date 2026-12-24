package dev.asf.workmanagement.core.application.entertasks;

import dev.asf.workmanagement.core.TaskPlans;
import dev.asf.workmanagement.core.domain.model.TaskPlan;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class EnterTasksCommandHandler extends DomainCommandHandler<EnterTasksCommand> {

    private final TaskPlans plans;

    public EnterTasksCommandHandler(TaskPlans plans) {
        this.plans = plans;
    }

    @Override
    public DomainCommandResponse handle(EnterTasksCommand command) {
        return DomainCommandResponse.successResponse(plans.change(command.workItemId(), (workItem, plan) -> {
            if (!command.pass().equals(workItem.runId())) {
                // A repeat from before a person resumed or answered: the work item waits for a later pass.
                return plan;
            }
            if (plan == null) {
                return TaskPlan.createNew(
                        command.workItemId(),
                        command.stage(),
                        command.planRun(),
                        command.maxParallel(),
                        command.pass(),
                        command.tasks());
            }
            plan.enter(command.pass());
            return plan;
        }));
    }
}
