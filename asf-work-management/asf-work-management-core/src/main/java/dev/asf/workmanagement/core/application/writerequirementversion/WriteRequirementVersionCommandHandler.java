package dev.asf.workmanagement.core.application.writerequirementversion;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.RequirementRules;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Work that runs keeps the version that it started with. */
public class WriteRequirementVersionCommandHandler extends DomainCommandHandler<WriteRequirementVersionCommand> {

    private final RequirementRepository requirements;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final RequirementRules rules;
    private final Clock clock;

    public WriteRequirementVersionCommandHandler(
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
    public DomainCommandResponse handle(WriteRequirementVersionCommand command) {
        return PlanningRefusedException.answer(() -> {
            projects.setUp(command.project());
            return transactions.inProject(command.project(), () -> {
                var backlog = backlogs.of(command.project());
                var requirement = RequirementRules.required(backlog, command.number());
                requirement.write(command.basedOn(), command.content(), command.actor(), clock.instant());
                rules.checkContent(command.project(), command.number(), command.content(), backlog);
                requirements.save(requirement);
                return requirement.latest().number();
            });
        });
    }
}
