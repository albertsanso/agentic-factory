package dev.asf.workmanagement.core;

import dev.asf.execution.api.SandboxApi;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.model.RequirementStatus;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** What an iteration must respect of the requirements, the repositories and the other iterations of its project. */
public class IterationPlans {

    private final IterationRepository iterations;
    private final RequirementWorkStarter starter;
    private final SandboxApi sandboxes;

    public IterationPlans(IterationRepository iterations, RequirementWorkStarter starter, SandboxApi sandboxes) {
        this.iterations = iterations;
        this.starter = starter;
        this.sandboxes = sandboxes;
    }

    public Iteration required(String project, int number) {
        return iterations.findIteration(project, number)
                .orElseThrow(() -> PlanningRefusedException.unknown("There is no iteration %d".formatted(number)));
    }

    /** Whether each of these versions can be in the plan. What is in it already stays, whatever happened to it. */
    public void checkChosen(Iteration iteration, Map<Integer, Integer> chosen, Backlog backlog) {
        chosen.forEach((number, version) -> {
            var requirement = RequirementRules.required(backlog, number);
            var subject = String.valueOf(number);
            if (requirement.version(version).isEmpty()) {
                throw PlanningRefusedException.invalid(
                        "Requirement %d has no version %d".formatted(number, version), subject);
            }
            var known = iteration.commitment(number);
            if (known.filter(commitment -> commitment.version() == version).isPresent()) {
                return;
            }
            if (requirement.level() == RequirementLevel.EPIC) {
                throw PlanningRefusedException.invalid(
                        "Requirement %d is an epic: commit its features or stories".formatted(number), subject);
            }
            if (backlog.status(number) == RequirementStatus.DELIVERED) {
                throw PlanningRefusedException.conflict(
                        "Requirement %d is delivered already".formatted(number), subject);
            }
            if (known.filter(commitment -> commitment.carriedOver()).isEmpty() && busy(backlog, number)) {
                var other = iterationOf(backlog, number);
                throw PlanningRefusedException.conflict(
                        other != null
                                ? "Requirement %d is in iteration %d: decide about it when that is closed"
                                        .formatted(number, other)
                                : "Work on requirement %d has started already, outside any iteration".formatted(number),
                        subject);
            }
        });
    }

    /** Whether work on it runs, or waits to start, so that another iteration cannot take it on. */
    static boolean busy(Backlog backlog, int number) {
        var works = backlog.works(number);
        var inForce = backlog.find(number).orElseThrow().inForce();
        return works.all().stream().anyMatch(RequirementWork::live)
                || !works.waiting().isEmpty()
                || (inForce != null && inForce.iteration() != null);
    }

    /** The iteration whose work on it runs or waits, or null. */
    private static Integer iterationOf(Backlog backlog, int number) {
        var inForce = backlog.find(number).orElseThrow().inForce();
        return inForce != null
                ? inForce.iteration()
                : backlog.works(number).all().stream()
                        .filter(RequirementWork::live)
                        .map(work -> work.link().iteration())
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElse(null);
    }

    /** What keeps a commitment from starting, or from being finished once it has. */
    Optional<PlanningRefusal> obstacle(
            ProjectView project, Scope.Entry entry, Backlog backlog, WorkflowRef workflow) {
        var number = entry.requirement().number();
        var open = backlog.works(number).open(entry.version());
        if (entry.left().isEmpty() && !open.isEmpty() && !entry.slices().isEmpty()) {
            return Optional.of(new PlanningRefusal(
                    PlanningRefusal.Reason.CONFLICT,
                    ("All work of requirement %d is done, and no test covers %s: write a new version, or take it out of "
                                    + "the scope")
                            .formatted(number, String.join(", ", open)),
                    String.valueOf(number)));
        }
        return starter.obstacle(project, entry.requirement(), entry.version(), workflow);
    }

    /** Refuses a start that would leave out some of the work, and names what is in the way. */
    public void checkStart(ProjectView project, Scope scope, Backlog backlog) {
        iterations.running(project.key()).ifPresent(running -> {
            throw PlanningRefusedException.conflict(
                    "Iteration %d must be closed first".formatted(running.number()), String.valueOf(running.number()));
        });
        scope.requireComplete();
        var configured = configured();
        for (var entry : scope.entries()) {
            obstacle(project, entry, backlog, project.workflow()).ifPresent(obstacle -> {
                throw PlanningRefusedException.of(obstacle);
            });
            requireConfigured(configured, entry.version().content().repository());
        }
    }

    List<String> configured() {
        try {
            return sandboxes.repositories();
        } catch (SandboxException e) {
            throw PlanningRefusedException.unavailable(
                    "The configured repositories cannot be read at the moment. Try again later.");
        }
    }

    static void requireConfigured(List<String> configured, String repository) {
        if (!configured.contains(repository)) {
            throw PlanningRefusedException.conflict(
                    "The repository '%s' is not configured".formatted(repository), "repository");
        }
    }

    /** The plan of the project no longer has the approval for this version of the requirement. */
    public void touched(String project, int requirement, int version) {
        iterations.planned(project)
                .filter(plan -> plan.commitment(requirement).filter(c -> c.version() == version).isPresent())
                .ifPresent(plan -> {
                    plan.touched();
                    iterations.save(plan);
                });
    }
}
