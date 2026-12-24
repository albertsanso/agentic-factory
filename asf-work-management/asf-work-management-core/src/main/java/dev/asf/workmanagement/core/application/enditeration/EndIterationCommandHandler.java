package dev.asf.workmanagement.core.application.enditeration;

import dev.asf.workmanagement.core.IterationEnds;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class EndIterationCommandHandler extends DomainCommandHandler<EndIterationCommand> {

    private final IterationEnds ends;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final IterationPlans plans;

    public EndIterationCommandHandler(
            IterationEnds ends,
            PlanningTransactions transactions,
            PlannedProjects projects,
            IterationPlans plans) {
        this.ends = ends;
        this.transactions = transactions;
        this.projects = projects;
        this.plans = plans;
    }

    @Override
    public DomainCommandResponse handle(EndIterationCommand command) {
        return PlanningRefusedException.answer(() -> {
            projects.setUp(command.project());
            return transactions.inProject(command.project(), () -> {
                ends.end(plans.required(command.project(), command.number()), command.actor());
                return command.number();
            });
        });
    }
}
