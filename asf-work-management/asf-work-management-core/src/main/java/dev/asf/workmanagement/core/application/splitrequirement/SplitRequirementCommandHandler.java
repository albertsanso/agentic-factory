package dev.asf.workmanagement.core.application.splitrequirement;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.RequirementRules;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SplitRequirementCommandHandler extends DomainCommandHandler<SplitRequirementCommand> {

    private final RequirementRepository requirements;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final IterationPlans plans;

    public SplitRequirementCommandHandler(
            RequirementRepository requirements,
            PlanningTransactions transactions,
            PlannedProjects projects,
            Backlogs backlogs,
            IterationPlans plans) {
        this.requirements = requirements;
        this.transactions = transactions;
        this.projects = projects;
        this.backlogs = backlogs;
        this.plans = plans;
    }

    @Override
    public DomainCommandResponse handle(SplitRequirementCommand command) {
        return PlanningRefusedException.answer(() -> {
            projects.setUp(command.project());
            return transactions.inProject(command.project(), () -> {
                var backlog = backlogs.of(command.project());
                var requirement = RequirementRules.required(backlog, command.number());
                var works = backlog.works(command.number());
                requirement.split(
                        command.version(),
                        command.revision(),
                        command.slices(),
                        works.open(),
                        works.hasWork(command.version()),
                        command.actor());
                requirements.save(requirement);
                plans.touched(command.project(), command.number(), command.version());
                return requirement.number();
            });
        });
    }
}
