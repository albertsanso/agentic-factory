package dev.asf.workmanagement.core;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Composes what people read about one requirement. */
public class RequirementReader {

    private final PlannedProjects projects;
    private final RequirementWorkStarter starter;
    private final ChangeDeliveryApi delivery;

    public RequirementReader(PlannedProjects projects, RequirementWorkStarter starter, ChangeDeliveryApi delivery) {
        this.projects = projects;
        this.starter = starter;
        this.delivery = delivery;
    }

    public RequirementDetails read(ProjectView project, Backlog backlog, Requirement requirement, String user) {
        var works = backlog.works(requirement.number());
        var latest = requirement.latest();
        var obstacle = obstacle(project, backlog, requirement);
        return new RequirementDetails(
                RequirementSummary.of(backlog, requirement.number()),
                requirement.revision(),
                requirement.versions(),
                latest.content().criteria().stream()
                        .map(criterion -> {
                            var serving = works.serving(criterion.id());
                            return new RequirementDetails.Criterion(
                                    criterion.id(),
                                    criterion.text(),
                                    works.covers(criterion.id()),
                                    serving.stream()
                                            .map(work -> work.coverage().get(criterion.id()))
                                            .filter(Objects::nonNull)
                                            .flatMap(coverage -> coverage.tests().stream())
                                            .distinct()
                                            .toList(),
                                    serving.stream().map(RequirementWork::id).toList());
                        })
                        .toList(),
                requirement.level() == RequirementLevel.EPIC ? List.of() : pieces(requirement, works, backlog),
                work(works.all()),
                backlog.children(requirement.number()).stream()
                        .map(child -> RequirementSummary.of(backlog, child.number()))
                        .toList(),
                latest.content().dependsOn().stream()
                        .map(number -> RequirementSummary.of(backlog, number))
                        .toList(),
                projects.maySubmit(user, project.key())
                        ? actions(project, requirement, works, obstacle)
                        : Set.of(),
                obstacle,
                projects.releases(project.workflow()));
    }

    private String obstacle(ProjectView project, Backlog backlog, Requirement requirement) {
        if (requirement.level() == RequirementLevel.EPIC) {
            return null;
        }
        var inForce = requirement.inForce();
        var version = inForce == null ? requirement.latest() : requirement.version(inForce.version()).orElseThrow();
        return starter.obstacle(project, requirement, version, RequirementWorkStarter.workflow(project, requirement))
                .map(PlanningRefusal::message)
                .orElse(null);
    }

    private static List<RequirementDetails.Piece> pieces(
            Requirement requirement, RequirementWorks works, Backlog backlog) {
        var inForce = requirement.inForce();
        var version = inForce == null ? requirement.latest() : requirement.version(inForce.version()).orElseThrow();
        return works.slices(version).stream()
                .map(slice -> new RequirementDetails.Piece(
                        version.number(),
                        slice,
                        works.of(version.number(), slice).map(RequirementWork::id).orElse(null),
                        backlog.waitsFor(works, version, slice)))
                .toList();
    }

    /** With the pull request of each, if one was opened. */
    List<RequirementDetails.Work> work(List<RequirementWork> items) {
        return items.stream().map(this::work).toList();
    }

    private RequirementDetails.Work work(RequirementWork item) {
        var pullRequest = delivery.find(item.id()).filter(view -> view.url() != null);
        return new RequirementDetails.Work(
                item,
                item.coverage().values().stream()
                        .flatMap(coverage -> coverage.tests().stream())
                        .distinct()
                        .sorted()
                        .toList(),
                pullRequest.map(view -> view.number()).orElse(null),
                pullRequest.map(view -> view.url()).orElse(null));
    }

    private static Set<RequirementAction> actions(
            ProjectView project, Requirement requirement, RequirementWorks works, String obstacle) {
        var actions = EnumSet.of(RequirementAction.WRITE, RequirementAction.ARRANGE);
        var latest = requirement.latest();
        var started = requirement.inForce() != null && requirement.inForce().version() == latest.number();
        if (requirement.level() == RequirementLevel.EPIC || started || works.hasWork(latest.number())) {
            return actions;
        }
        if (!latest.content().criteria().isEmpty()) {
            actions.add(RequirementAction.SPLIT);
            if (project.iterations() == null && obstacle == null && !works.slices(latest).isEmpty()) {
                actions.add(RequirementAction.START);
            }
        }
        return actions;
    }
}
