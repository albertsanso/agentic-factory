package dev.asf.workmanagement.core.application.submitscope;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.Scope;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SubmitScopeCommandHandler extends DomainCommandHandler<SubmitScopeCommand> {

    private final IterationRepository iterations;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final IterationPlans plans;
    private final Clock clock;

    public SubmitScopeCommandHandler(
            IterationRepository iterations,
            PlanningTransactions transactions,
            PlannedProjects projects,
            Backlogs backlogs,
            IterationPlans plans,
            Clock clock) {
        this.iterations = iterations;
        this.transactions = transactions;
        this.projects = projects;
        this.backlogs = backlogs;
        this.plans = plans;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(SubmitScopeCommand command) {
        return PlanningRefusedException.answer(() -> {
            var project = projects.iterating(command.project());
            return transactions.inProject(command.project(), () -> {
                var iteration = plans.required(command.project(), command.number());
                var scope = Scope.of(iteration, backlogs.of(command.project()));
                scope.requireComplete();
                iteration.submit(
                        command.revision(),
                        scope.digest(project.workflow()),
                        projects.scopeApprovers(project.workflow()),
                        command.actor(),
                        clock.instant(),
                        projects.scopesNeedSignature(project.workflow()));
                iterations.save(iteration);
                return iteration.number();
            });
        });
    }
}
