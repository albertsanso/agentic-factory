package dev.asf.workmanagement.core;

import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.core.Backlog.Due;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementLink;
import dev.asf.workmanagement.core.domain.model.RequirementVersion;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

/**
 * Creates the work items of the slices that may start now, all in the transaction of the caller. Their IDs follow
 * from what they are for, so that a repeat cannot create another one.
 */
public class RequirementWorkStarter {

    /** The channel of the intents that come from a requirement and not from a person. */
    public static final String CHANNEL = "requirement";

    private final WorkItemRepository workItems;
    private final Backlogs backlogs;
    private final PlannedProjects projects;
    private final Clock clock;

    public RequirementWorkStarter(
            WorkItemRepository workItems, Backlogs backlogs, PlannedProjects projects, Clock clock) {
        this.workItems = workItems;
        this.backlogs = backlogs;
        this.projects = projects;
        this.clock = clock;
    }

    /**
     * What keeps work of this version from starting, whatever it waits for: something that a person must change.
     *
     * @param workflow the version that the work would follow
     */
    public Optional<PlanningRefusal> obstacle(
            ProjectView project, Requirement requirement, RequirementVersion version, WorkflowRef workflow) {
        var repository = version.content().repository();
        if (repository == null) {
            return obstacle("Requirement %d names no repository yet".formatted(requirement.number()), "repository");
        }
        if (version.content().criteria().isEmpty()) {
            return obstacle(
                    "Requirement %d has no acceptance criterion yet".formatted(requirement.number()), "criteria");
        }
        if (!projects.owns(project.key(), repository)) {
            return obstacle(
                    "Requirement %d names '%s', which is no repository of this project any more"
                            .formatted(requirement.number(), repository),
                    "repository");
        }
        if (!projects.maySubmit(requirement.owner(), project.key())) {
            return obstacle(
                    "%s, who owns the requirement %d, can no longer submit intents to this project"
                            .formatted(requirement.owner(), requirement.number()),
                    "owner");
        }
        return projects.unfit(workflow)
                .map(reason -> new PlanningRefusal(PlanningRefusal.Reason.CONFLICT, reason, "workflow"));
    }

    private static Optional<PlanningRefusal> obstacle(String message, String subject) {
        return Optional.of(new PlanningRefusal(PlanningRefusal.Reason.CONFLICT, message, subject));
    }

    /**
     * Starts everything that is due in the project. A slice with an obstacle keeps waiting, and the page of its
     * requirement says why; it must not keep others from starting. Answers with the number of new work items.
     */
    public int startDue(ProjectView project) {
        int started = 0;
        for (var due : backlogs.of(project.key()).due()) {
            var workflow = workflow(project, due.requirement());
            if (obstacle(project, due.requirement(), due.version(), workflow).isEmpty()) {
                create(project, due, workflow);
                started++;
            }
        }
        return started;
    }

    /** The version that work of a requirement in force follows. */
    public static WorkflowRef workflow(ProjectView project, Requirement requirement) {
        return requirement.inForce() == null || requirement.inForce().workflow() == null
                ? project.workflow()
                : requirement.inForce().workflow();
    }

    private void create(ProjectView project, Due due, WorkflowRef workflow) {
        var requirement = due.requirement();
        var iteration = requirement.inForce().iteration();
        var name = "requirement/%s/%d/%d/%s/%s".formatted(
                project.key(), requirement.number(), due.version().number(), due.slice().id(), iteration);
        var id = new WorkItemId(id(name + "/work-item"));
        if (workItems.find(id).isPresent()) {
            return;
        }
        var intent = Intent.ofRequirement(
                id(name + "/intent"),
                CHANNEL,
                requirement.owner(),
                due.version().content().repository(),
                IntentText.of(requirement, due.version(), due.slice()),
                clock.instant());
        workItems.create(
                intent,
                WorkItem.createForRequirement(
                        id,
                        intent,
                        project.key(),
                        workflow,
                        new RequirementLink(
                                requirement.number(),
                                due.version().number(),
                                due.slice().id(),
                                due.slice().criteria(),
                                iteration)));
    }

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }
}
