package dev.asf.workmanagement.core.application.arrangerequirement;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.RequirementRules;
import dev.asf.workmanagement.core.RequirementWorkStarter;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Work that waited only because its owner could no longer submit it starts with the new owner. */
public class ArrangeRequirementCommandHandler extends DomainCommandHandler<ArrangeRequirementCommand> {

    private final RequirementRepository requirements;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final RequirementRules rules;
    private final RequirementWorkStarter starter;

    public ArrangeRequirementCommandHandler(
            RequirementRepository requirements,
            PlanningTransactions transactions,
            PlannedProjects projects,
            Backlogs backlogs,
            RequirementRules rules,
            RequirementWorkStarter starter) {
        this.requirements = requirements;
        this.transactions = transactions;
        this.projects = projects;
        this.backlogs = backlogs;
        this.rules = rules;
        this.starter = starter;
    }

    @Override
    public DomainCommandResponse handle(ArrangeRequirementCommand command) {
        return PlanningRefusedException.answer(() -> {
            var project = projects.setUp(command.project());
            return transactions.inProject(command.project(), () -> {
                var backlog = backlogs.of(command.project());
                var requirement = RequirementRules.required(backlog, command.number());
                var change = command.arrangement();
                var ownerBefore = requirement.owner();
                if (change.owner() != null) {
                    rules.checkOwner(command.project(), change.owner());
                }
                if (change.parent() != null) {
                    rules.checkParent(change.parent().orElse(null), backlog);
                }
                requirement.arrange(
                        command.revision(),
                        change.priority() == null ? requirement.priority() : change.priority().orElse(null),
                        change.owner() == null ? ownerBefore : change.owner(),
                        change.parent() == null ? requirement.parent() : change.parent().orElse(null),
                        command.actor());
                requirements.save(requirement);
                if (!requirement.owner().equals(ownerBefore)) {
                    starter.startDue(project);
                }
                return requirement.number();
            });
        });
    }
}
