package dev.asf.workmanagement.core.application.startdueslices;

import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.RequirementWorkStarter;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class StartDueSlicesCommandHandler extends DomainCommandHandler<StartDueSlicesCommand> {

    private final WorkItemRepository workItems;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final RequirementWorkStarter starter;

    public StartDueSlicesCommandHandler(
            WorkItemRepository workItems,
            PlanningTransactions transactions,
            PlannedProjects projects,
            RequirementWorkStarter starter) {
        this.workItems = workItems;
        this.transactions = transactions;
        this.projects = projects;
        this.starter = starter;
    }

    @Override
    public DomainCommandResponse handle(StartDueSlicesCommand command) {
        return PlanningRefusedException.answer(() -> workItems.find(command.workItemId())
                .filter(workItem -> workItem.requirement() != null)
                .map(workItem -> projects.find(workItem.project()))
                .map(project -> transactions.inProject(project.key(), () -> starter.startDue(project)))
                .orElse(0));
    }
}
