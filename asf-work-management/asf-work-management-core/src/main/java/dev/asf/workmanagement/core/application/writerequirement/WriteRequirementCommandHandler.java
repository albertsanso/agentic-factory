package dev.asf.workmanagement.core.application.writerequirement;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.RequirementRules;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class WriteRequirementCommandHandler extends DomainCommandHandler<WriteRequirementCommand> {

    private final RequirementRepository requirements;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final RequirementRules rules;
    private final Clock clock;

    public WriteRequirementCommandHandler(
            RequirementRepository requirements,
            PlanningTransactions transactions,
            PlannedProjects projects,
            Backlogs backlogs,
            RequirementRules rules,
            Clock clock) {
        this.requirements = requirements;
        this.transactions = transactions;
        this.projects = projects;
        this.backlogs = backlogs;
        this.rules = rules;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(WriteRequirementCommand command) {
        return PlanningRefusedException.answer(() -> {
            projects.setUp(command.project());
            return transactions.inProject(command.project(), () -> {
                var backlog = backlogs.of(command.project());
                rules.checkOwner(command.project(), command.owner());
                rules.checkParent(command.parent(), backlog);
                rules.checkContent(command.project(), null, command.content(), backlog);
                var requirement = Requirement.createNew(
                        command.project(),
                        requirements.nextNumber(command.project()),
                        command.level(),
                        command.parent(),
                        command.priority(),
                        command.owner(),
                        command.content(),
                        command.actor(),
                        clock.instant());
                requirements.save(requirement);
                return requirement.number();
            });
        });
    }
}
