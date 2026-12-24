package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.Circle;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementContent;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import java.util.HashMap;
import java.util.List;

/** What a requirement must respect of the others of its project, its people and its repositories. */
public class RequirementRules {

    private final PlannedProjects projects;

    public RequirementRules(PlannedProjects projects) {
        this.projects = projects;
    }

    /** {@code number} is null for a requirement that does not exist yet, which nothing can depend on. */
    public void checkContent(String project, Integer number, RequirementContent content, Backlog backlog) {
        if (content.repository() != null && !projects.owns(project, content.repository())) {
            throw PlanningRefusedException.invalid(
                    "'%s' is no repository of this project".formatted(content.repository()), "repository");
        }
        for (var other : content.dependsOn()) {
            var found = backlog.find(other)
                    .orElseThrow(() -> PlanningRefusedException.invalid(
                            "There is no requirement %d to depend on".formatted(other), "dependsOn"));
            if (found.level() == RequirementLevel.EPIC) {
                throw PlanningRefusedException.invalid(
                        "Requirement %d is an epic: depend on its features or stories".formatted(other), "dependsOn");
            }
        }
        if (number != null) {
            var waits = new HashMap<Integer, List<Integer>>();
            backlog.ordered().forEach(r -> waits.put(r.number(), r.latest().content().dependsOn()));
            waits.put(number, content.dependsOn());
            Circle.in(waits).ifPresent(circle -> {
                throw PlanningRefusedException.invalid(
                        "These requirements depend on each other: "
                                + String.join(", ", circle.stream().map(String::valueOf).toList()),
                        "dependsOn");
            });
        }
    }

    public void checkOwner(String project, String owner) {
        if (owner != null && !owner.isBlank() && !projects.maySubmit(owner, project)) {
            throw PlanningRefusedException.invalid(
                    "'%s' cannot submit intents to this project, so they cannot own a requirement".formatted(owner),
                    "owner");
        }
    }

    public void checkParent(Integer parent, Backlog backlog) {
        if (parent != null
                && backlog.find(parent).filter(r -> r.level() == RequirementLevel.EPIC).isEmpty()) {
            throw PlanningRefusedException.invalid("%d is no epic of this project".formatted(parent), "parent");
        }
    }

    static PlanningRefusedException unknown(int number) {
        return PlanningRefusedException.unknown("There is no requirement %d".formatted(number));
    }

    public static Requirement required(Backlog backlog, int number) {
        return backlog.find(number).orElseThrow(() -> unknown(number));
    }
}
