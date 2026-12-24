package dev.asf.workmanagement.core.application.startrequirement;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.RequirementRules;
import dev.asf.workmanagement.core.RequirementWorkStarter;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Creates the work items that nothing holds back and puts the version in force, together or not at all. */
public class StartRequirementCommandHandler extends DomainCommandHandler<StartRequirementCommand> {

    private final RequirementRepository requirements;
    private final PlanningTransactions transactions;
    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final RequirementWorkStarter starter;
    private final SandboxApi sandboxes;

    public StartRequirementCommandHandler(
            RequirementRepository requirements,
            PlanningTransactions transactions,
            PlannedProjects projects,
            Backlogs backlogs,
            RequirementWorkStarter starter,
            SandboxApi sandboxes) {
        this.requirements = requirements;
        this.transactions = transactions;
        this.projects = projects;
        this.backlogs = backlogs;
        this.starter = starter;
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainCommandResponse handle(StartRequirementCommand command) {
        return PlanningRefusedException.answer(() -> {
            var project = projects.setUp(command.project());
            if (project.iterations() != null) {
                throw PlanningRefusedException.conflict(
                        "This project works in iterations: its work starts with one", null);
            }
            return transactions.inProject(command.project(), () -> {
                var backlog = backlogs.of(command.project());
                var requirement = RequirementRules.required(backlog, command.number());
                if (requirement.level() == RequirementLevel.EPIC) {
                    throw PlanningRefusedException.conflict(
                            "An epic gets no work of its own: start its features or stories", null);
                }
                var version = requirement.latest();
                requirement.start(command.version(), command.actor());
                starter.obstacle(project, requirement, version, project.workflow()).ifPresent(obstacle -> {
                    throw PlanningRefusedException.of(obstacle);
                });
                requireConfigured(version.content().repository());
                var works = backlog.works(command.number());
                if (!works.hasWork(version.number()) && works.slices(version).isEmpty()) {
                    throw PlanningRefusedException.conflict(
                            "There is nothing to start: every criterion is covered or being worked on", null);
                }
                requirements.save(requirement);
                return starter.startDue(project);
            });
        });
    }

    private void requireConfigured(String repository) {
        try {
            if (!sandboxes.repositories().contains(repository)) {
                throw PlanningRefusedException.conflict(
                        "The repository '%s' is not configured".formatted(repository), "repository");
            }
        } catch (SandboxException e) {
            throw PlanningRefusedException.unavailable(
                    "The configured repositories cannot be read at the moment. Try again later.");
        }
    }
}
