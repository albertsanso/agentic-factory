package dev.asf.workmanagement.core.application.changeiteration;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** A scope that exceeds the capacity is stored all the same, and cannot be submitted. */
public class ChangeIterationCommandHandler extends DomainCommandHandler<ChangeIterationCommand> {

    private final IterationRepository iterations;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final IterationPlans plans;

    public ChangeIterationCommandHandler(
            IterationRepository iterations,
            PlanningTransactions transactions,
            PlannedProjects projects,
            Backlogs backlogs,
            IterationPlans plans) {
        this.iterations = iterations;
        this.transactions = transactions;
        this.projects = projects;
        this.backlogs = backlogs;
        this.plans = plans;
    }

    @Override
    public DomainCommandResponse handle(ChangeIterationCommand command) {
        return PlanningRefusedException.answer(() -> {
            projects.iterating(command.project());
            return transactions.inProject(command.project(), () -> {
                var iteration = plans.required(command.project(), command.number());
                iteration.requireRead(command.revision());
                plans.checkChosen(iteration, command.chosen(), backlogs.of(command.project()));
                iteration.plan(
                        command.revision(),
                        command.goal(),
                        command.weeks(),
                        command.capacity(),
                        command.chosen(),
                        command.actor());
                iterations.save(iteration);
                return iteration.number();
            });
        });
    }
}
