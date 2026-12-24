package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.core.ImpactAnalysis.Impact;
import dev.asf.workmanagement.core.domain.model.Commitment;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.ScopeChange;
import dev.asf.workmanagement.core.domain.model.WorkItemAction;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.Map;

/** Checks and carries out changes of the scope of an active iteration, in the transaction of the caller. */
public class ScopeChanges {

    private final IterationRepository iterations;
    private final RequirementRepository requirements;
    private final WorkItemRepository workItems;
    private final IterationPlans plans;
    private final RequirementWorkStarter starter;

    public ScopeChanges(
            IterationRepository iterations,
            RequirementRepository requirements,
            WorkItemRepository workItems,
            IterationPlans plans,
            RequirementWorkStarter starter) {
        this.iterations = iterations;
        this.requirements = requirements;
        this.workItems = workItems;
        this.plans = plans;
        this.starter = starter;
    }

    /** What the change does, or a refusal of one that cannot be. {@code to} is null to take the requirement out. */
    public Impact impact(
            Iteration iteration, Backlog backlog, int number, Integer to, Map<WorkItemId, Boolean> cancels) {
        iteration.requireActive();
        var requirement = RequirementRules.required(backlog, number);
        var subject = String.valueOf(number);
        var from = iteration.commitment(number).map(Commitment::version).orElse(null);
        if (from == null && to == null) {
            throw PlanningRefusedException.conflict(
                    "Requirement %d is no part of the iteration".formatted(number), subject);
        }
        if (to != null) {
            if (to.equals(from)) {
                throw PlanningRefusedException.conflict(
                        "The iteration commits version %d of requirement %d already".formatted(to, number), subject);
            }
            if (from == null) {
                plans.checkChosen(iteration, Map.of(number, to), backlog);
            } else if (requirement.version(to).isEmpty()) {
                throw PlanningRefusedException.invalid(
                        "Requirement %d has no version %d".formatted(number, to), subject);
            }
            // Its slices would have the names of those that were given up, which do not start twice in one iteration.
            if (backlog.works(number).all().stream().anyMatch(work -> work.cancelled()
                    && work.link().version() == to
                    && Integer.valueOf(iteration.number()).equals(work.link().iteration()))) {
                throw PlanningRefusedException.conflict(
                        ("Work on version %d of requirement %d was cancelled in this iteration: write a new version to "
                                        + "take it up again")
                                .formatted(to, number),
                        subject);
            }
        }
        return ImpactAnalysis.of(iteration, backlog, number, to, cancels);
    }

    /** Only work that the change affects can be decided about with it: a change is no way to cancel anything else. */
    public void requireAffected(Impact impact, Map<WorkItemId, Boolean> cancels) {
        for (var id : cancels.keySet()) {
            if (impact.work().stream().noneMatch(work -> work.live() && work.id().equals(id))) {
                throw PlanningRefusedException.conflict(
                        "The change does not affect this work item, or it is done", id.toString());
            }
        }
    }

    /** Refuses a change that could not be carried out as a whole. */
    public void requireApplicable(ProjectView project, Iteration iteration, Backlog backlog, Impact impact) {
        if (!impact.undecided().isEmpty()) {
            throw PlanningRefusedException.conflict(
                    "Decide for each affected work item that is not done whether it goes on or is cancelled",
                    impact.undecided().getFirst().toString());
        }
        // One that makes the scope smaller is possible also while it is too large.
        if (impact.after().workItems() > impact.before().workItems()) {
            Scope.requireFits(impact.excess());
        }
        if (impact.to() != null) {
            var requirement = RequirementRules.required(backlog, impact.requirement());
            var version = requirement.version(impact.to()).orElseThrow();
            starter.obstacle(project, requirement, version, iteration.workflow()).ifPresent(obstacle -> {
                throw PlanningRefusedException.of(obstacle);
            });
            IterationPlans.requireConfigured(plans.configured(), version.content().repository());
        }
    }

    /** Commits, starts and cancels, all of it or nothing. */
    public void apply(ProjectView project, Iteration iteration, Backlog backlog, ScopeChange change, String person) {
        iteration.changeScope(change.requirement(), change.to(), change.submission().submittedBy());
        iterations.save(iteration);
        change.applied();
        iterations.save(change);
        change.cancels().forEach((id, cancel) -> {
            if (cancel) {
                workItems.update(id, workItem -> {
                    if (!workItem.allowedActions().contains(WorkItemAction.CANCEL)) {
                        // It ended after the analysis had been read: nothing of the change is done.
                        throw PlanningRefusedException.conflict(
                                "Work that the change affects has ended in the meantime. Look at its effect again",
                                id.toString());
                    }
                    workItem.cancel(person);
                });
            }
        });
        var requirement = RequirementRules.required(backlog, change.requirement());
        if (change.to() == null) {
            requirement.release();
        } else {
            requirement.commit(change.to(), iteration.number(), iteration.workflow());
        }
        requirements.save(requirement);
        starter.startDue(project);
    }
}
