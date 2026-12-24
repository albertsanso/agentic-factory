package dev.asf.workmanagement.core.application.closeiteration;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationClosing;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** What was decided, the report and the next plan are stored together. */
public class CloseIterationCommandHandler extends DomainCommandHandler<CloseIterationCommand> {

    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final IterationPlans plans;
    private final IterationClosing closing;

    public CloseIterationCommandHandler(
            PlanningTransactions transactions,
            PlannedProjects projects,
            Backlogs backlogs,
            IterationPlans plans,
            IterationClosing closing) {
        this.transactions = transactions;
        this.projects = projects;
        this.backlogs = backlogs;
        this.plans = plans;
        this.closing = closing;
    }

    @Override
    public DomainCommandResponse handle(CloseIterationCommand command) {
        return PlanningRefusedException.answer(() -> {
            var project = projects.iterating(command.project());
            return transactions.inProject(command.project(), () -> {
                var iteration = plans.required(command.project(), command.number());
                iteration.requireInReview();
                closing.close(project, iteration, backlogs.of(command.project()), command.decisions(), command.actor());
                return command.number();
            });
        });
    }
}
