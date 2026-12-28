package dev.asf.workmanagement.core.application.startiteration;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.RequirementWorkStarter;
import dev.asf.workmanagement.core.Scope;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** The state of the iteration, the versions in force and the first work items are stored in one transaction. */
public class StartIterationCommandHandler extends DomainCommandHandler<StartIterationCommand> {

    private final IterationRepository iterations;
    private final RequirementRepository requirements;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final IterationPlans plans;
    private final RequirementWorkStarter starter;
    private final Clock clock;

    public StartIterationCommandHandler(
            IterationRepository iterations,
            RequirementRepository requirements,
            PlanningTransactions transactions,
            PlannedProjects projects,
            Backlogs backlogs,
            IterationPlans plans,
            RequirementWorkStarter starter,
            Clock clock) {
        this.iterations = iterations;
        this.requirements = requirements;
        this.transactions = transactions;
        this.projects = projects;
        this.backlogs = backlogs;
        this.plans = plans;
        this.starter = starter;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(StartIterationCommand command) {
        return PlanningRefusedException.answer(() -> {
            projects.iterating(command.project());
            // An iteration that starts right after the last one was closed must not take the version from before.
            projects.settleWorkflow(command.project());
            var project = projects.iterating(command.project());
            return transactions.inProject(command.project(), () -> {
                var iteration = plans.required(command.project(), command.number());
                if (iteration.status() == IterationStatus.ACTIVE) {
                    // A repeat: its work exists.
                    return 0;
                }
                var backlog = backlogs.of(command.project());
                var scope = Scope.of(iteration, backlog);
                plans.checkStart(project, scope, backlog);
                iteration.start(
                        scope.digest(project.workflow()),
                        projects.scopeApprovers(project.workflow()),
                        project.workflow(),
                        command.actor(),
                        clock.instant());
                iterations.save(iteration);
                for (var entry : scope.entries()) {
                    entry.requirement().commit(entry.version().number(), iteration.number(), project.workflow());
                    requirements.save(entry.requirement());
                }
                return starter.startDue(project);
            });
        });
    }
}
