package dev.asf.workmanagement.core;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.core.domain.model.Deferral;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import dev.asf.workmanagement.core.domain.model.Proposal;
import dev.asf.workmanagement.core.domain.model.ScopeChange;
import dev.asf.workmanagement.core.domain.model.Submission;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemList;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Composes what people read about iterations. */
public class IterationReader {

    private static final int USUAL = 20;

    private final PlannedProjects projects;
    private final IterationRepository iterations;
    private final RequirementReader requirements;
    private final IterationPlans plans;
    private final IterationReports reports;
    private final ScopeChanges changes;
    private final ChangeDeliveryApi delivery;
    private final WorkItemList workItems;
    private final RunCosts costs;

    public IterationReader(
            PlannedProjects projects,
            IterationRepository iterations,
            RequirementReader requirements,
            IterationPlans plans,
            IterationReports reports,
            ScopeChanges changes,
            ChangeDeliveryApi delivery,
            WorkItemList workItems,
            RunCosts costs) {
        this.projects = projects;
        this.iterations = iterations;
        this.requirements = requirements;
        this.plans = plans;
        this.reports = reports;
        this.changes = changes;
        this.delivery = delivery;
        this.workItems = workItems;
        this.costs = costs;
    }

    public IterationsView all(ProjectView project, String user) {
        var all = iterations.iterations(project.key());
        var reason = project.key().equals(ProjectView.DEFAULT)
                ? "The default project has no iterations: set up a project for them"
                : project.iterations() == null
                        ? "The project works in continuous flow. An operator can choose iterations in its settings"
                        : null;
        return new IterationsView(
                all.stream().map(IterationSummary::of).toList(),
                reason == null
                        && all.stream().noneMatch(Iteration::plannable)
                        && projects.maySubmit(user, project.key()),
                reason,
                usualCost(project.key()));
    }

    /** The median of what the last finished work items of the project cost. */
    private BigDecimal usualCost(String project) {
        var done = workItems.find(
                Optional.of(Set.of(project)), null, null, null, Set.of(WorkItemStatus.DONE), null, USUAL);
        var known = costs.ofWorkItems(done.stream().map(WorkItemSummary::id).toList()).values().stream()
                .map(RunCosts.Cost::costUsd)
                .sorted()
                .toList();
        return known.isEmpty() ? null : known.get(known.size() / 2);
    }

    /** The proposals of an iteration, newest first: what {@link #read} is given. */
    public List<Proposal> proposals(String project, int iteration) {
        return iterations.proposals(project, iteration);
    }

    /**
     * {@code proposals} must have been read before {@code iteration}: a proposal is applied together with the scope
     * that it changes, so one that is read as applied is then also in the iteration.
     */
    public IterationDetails read(
            ProjectView project, Iteration iteration, Backlog backlog, String user, List<Proposal> proposals) {
        var scope = Scope.of(iteration, backlog);
        // What has started follows its own version, whatever the project follows by now.
        var workflow = iteration.workflow() == null ? project.workflow() : iteration.workflow();
        var approval = approval(project, iteration, scope, workflow, user);
        var committed = scope.entries().stream()
                .map(entry -> committed(project, backlog, entry, workflow))
                .toList();
        var obstacle = obstacle(project, iteration, scope, approval, committed);
        return new IterationDetails(
                iteration.state(),
                iteration.capacity(),
                scope.use(),
                scope.excess(),
                committed,
                iteration.removed(),
                approval,
                requirements.work(Scope.work(iteration, backlog)),
                scope.entries().stream()
                        .map(entry -> entry.version().content().repository())
                        .filter(repository -> repository != null && !delivery.delivers(repository))
                        .distinct()
                        .sorted()
                        .toList(),
                projects.maySubmit(user, project.key()) && project.iterations() != null
                        ? actions(iteration, scope, approval, obstacle, proposals.stream().anyMatch(Proposal::running))
                        : Set.of(),
                obstacle,
                report(iteration, backlog),
                iterations.changes(project.key(), iteration.number()).stream()
                        .map(change -> change(iteration, backlog, change, user))
                        .toList(),
                proposals.stream().findFirst().map(last -> proposal(iteration, backlog, last)).orElse(null));
    }

    /** Of a closed iteration what was stored, and before that what it comes to now; null before it starts. */
    private IterationReport report(Iteration iteration, Backlog backlog) {
        if (iteration.plannable()) {
            return null;
        }
        return iterations
                .findReport(iteration.project(), iteration.number())
                .orElseGet(() -> reports.of(iteration, backlog, Map.of()));
    }

    private IterationDetails.Committed committed(
            ProjectView project, Backlog backlog, Scope.Entry entry, WorkflowRef workflow) {
        var requirement = entry.requirement();
        var works = backlog.works(requirement.number());
        return new IterationDetails.Committed(
                RequirementSummary.of(backlog, requirement.number()),
                entry.version().number(),
                requirement.latest().number(),
                entry.commitment().chosenBy(),
                entry.commitment().carriedOver(),
                entry.left().size(),
                works.open(entry.version()),
                entry.slices().stream()
                        .map(slice -> new RequirementDetails.Piece(
                                entry.version().number(),
                                slice,
                                works.of(entry.version().number(), slice).map(RequirementWork::id).orElse(null),
                                backlog.waitsFor(works, entry.version(), slice)))
                        .toList(),
                backlog.unfinishedDependencies(entry.version()),
                plans.obstacle(project, entry, backlog, workflow)
                        .map(PlanningRefusal::message)
                        .orElse(null));
    }

    private IterationDetails.Approval approval(
            ProjectView project, Iteration iteration, Scope scope, WorkflowRef workflow, String user) {
        var roles = projects.scopeApprovers(workflow);
        var digest = scope.digest(workflow);
        var submission = iteration.submission();
        var outdated = iteration.plannable() && submission != null && !submission.digest().equals(digest);
        var waiting = iteration.status() == IterationStatus.SUBMITTED && !outdated;
        var decidable = waiting ? decidable(submission, user, project.key()) : List.<String>of();
        return new IterationDetails.Approval(
                roles,
                submission == null || outdated ? roles : submission.missingRoles(),
                digest,
                submission == null ? null : submission.submittedBy(),
                submission == null ? null : submission.submittedAt(),
                outdated,
                submission == null ? List.of() : submission.decisions(),
                decidable,
                waiting && decidable.isEmpty() ? undecidable(submission, user) : null,
                submission == null || outdated
                        ? projects.scopesNeedSignature(workflow)
                        : submission.needsSignature());
    }

    private IterationDetails.LastProposal proposal(Iteration iteration, Backlog backlog, Proposal last) {
        var titles = new TreeMap<Integer, String>();
        Stream.concat(last.deferrals().stream().map(Deferral::requirement), last.leftOut().stream())
                .forEach(number -> backlog.find(number)
                        .ifPresent(found -> titles.put(number, found.latest().content().title())));
        return new IterationDetails.LastProposal(
                last.status(),
                last.requestedBy(),
                last.requestedAt(),
                last.reason(),
                last.judgments(),
                last.deferrals(),
                titles,
                reports.planning(iteration));
    }

    private IterationDetails.Change change(Iteration iteration, Backlog backlog, ScopeChange change, String user) {
        var submission = change.submission();
        ImpactAnalysis.Impact impact = null;
        String problem = null;
        if (change.open()) {
            try {
                impact = changes.impact(iteration, backlog, change.requirement(), change.to(), change.cancels());
                problem = impact.digest().equals(submission.digest())
                        ? null
                        : "Work that it affects has moved on since it was submitted: submit it once more";
            } catch (PlanningRefusedException e) {
                problem = e.refusal().message();
            }
        }
        var decidable = change.open() ? decidable(submission, user, iteration.project()) : List.<String>of();
        return new IterationDetails.Change(
                change.id(),
                RequirementSummary.of(backlog, change.requirement()),
                change.from(),
                change.to(),
                change.status(),
                submission,
                impact,
                problem,
                decidable,
                change.open() && decidable.isEmpty() ? undecidable(submission, user) : null);
    }

    /** The roles that this user can decide for at this moment. */
    List<String> decidable(Submission submission, String user, String project) {
        if (submission.refused() || submission.decidedBy(user) || submission.missingRoles().isEmpty()) {
            return List.of();
        }
        var held = projects.approverRolesOf(user, project);
        return submission.missingRoles().stream().filter(held::contains).toList();
    }

    static String undecidable(Submission submission, String user) {
        if (submission.missingRoles().isEmpty()) {
            return null;
        }
        return submission.decidedBy(user)
                ? "You have decided already: each role needs another person"
                : "It needs somebody who approves as " + String.join(" or ", submission.missingRoles())
                        + " in this project";
    }

    /** Why a plan cannot start now, by what is in the way first. */
    private String obstacle(
            ProjectView project,
            Iteration iteration,
            Scope scope,
            IterationDetails.Approval approval,
            List<IterationDetails.Committed> committed) {
        if (!iteration.plannable()) {
            return null;
        }
        if (scope.entries().isEmpty()) {
            return "The iteration commits no requirement";
        }
        for (var commitment : committed) {
            if (commitment.obstacle() != null) {
                return commitment.obstacle();
            }
        }
        if (!scope.excess().isEmpty()) {
            return "The scope exceeds the capacity";
        }
        if (!approval.requiredRoles().isEmpty()
                && (iteration.status() != IterationStatus.SUBMITTED || !approval.missingRoles().isEmpty())) {
            return "The scope is not approved yet";
        }
        return iterations.running(project.key())
                .map(running -> "Iteration %d must be closed first".formatted(running.number()))
                .orElse(null);
    }

    private static Set<IterationAction> actions(
            Iteration iteration,
            Scope scope,
            IterationDetails.Approval approval,
            String obstacle,
            boolean proposing) {
        var actions = EnumSet.noneOf(IterationAction.class);
        if (iteration.status() == IterationStatus.ACTIVE) {
            actions.add(IterationAction.CHANGE_SCOPE);
            actions.add(IterationAction.END);
        }
        if (iteration.status() == IterationStatus.IN_REVIEW) {
            actions.add(IterationAction.CLOSE);
        }
        if (iteration.plannable()) {
            actions.add(IterationAction.CHANGE);
            if (iteration.status() == IterationStatus.PLANNED && !iteration.goal().isEmpty() && !proposing) {
                actions.add(IterationAction.PROPOSE);
            }
            if (!approval.requiredRoles().isEmpty()
                    && !scope.entries().isEmpty()
                    && scope.excess().isEmpty()
                    && (iteration.status() == IterationStatus.PLANNED || approval.outdated())) {
                actions.add(IterationAction.SUBMIT);
            }
            if (obstacle == null) {
                actions.add(IterationAction.START);
            }
        }
        return actions;
    }

    /** Everything that waits for this user, over all projects that they see. */
    public List<ScopeApproval> approvals(String user, Backlogs backlogs) {
        return Stream.concat(
                        iterations.submitted().stream()
                                .filter(iteration -> projects.sees(user, iteration.project()))
                                .flatMap(iteration -> scopeApproval(iteration, user, backlogs).stream()),
                        iterations.submittedChanges().stream()
                                .filter(change -> projects.sees(user, change.project()))
                                .flatMap(change -> changeApproval(change, user).stream()))
                .toList();
    }

    /** Also one whose work has moved on: whoever has the role can refuse it, and sees why it cannot be approved. */
    private Optional<ScopeApproval> changeApproval(ScopeChange change, String user) {
        var roles = decidable(change.submission(), user, change.project());
        return roles.isEmpty()
                ? Optional.empty()
                : Optional.of(new ScopeApproval(
                        change.project(),
                        change.iteration(),
                        change.id(),
                        iterations.findIteration(change.project(), change.iteration()).orElseThrow().goal(),
                        roles,
                        change.submission().submittedBy(),
                        change.submission().submittedAt()));
    }

    private Optional<ScopeApproval> scopeApproval(Iteration iteration, String user, Backlogs backlogs) {
        var project = projects.find(iteration.project());
        var submission = iteration.submission();
        var roles = decidable(submission, user, iteration.project());
        if (roles.isEmpty()
                || !Scope.of(iteration, backlogs.of(iteration.project()))
                        .digest(project.workflow())
                        .equals(submission.digest())) {
            return Optional.empty();
        }
        return Optional.of(new ScopeApproval(
                iteration.project(),
                iteration.number(),
                null,
                iteration.goal(),
                roles,
                submission.submittedBy(),
                submission.submittedAt()));
    }
}
