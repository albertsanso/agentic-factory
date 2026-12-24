package dev.asf.workmanagement.core;

import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.core.IterationReport.Decision;
import dev.asf.workmanagement.core.domain.model.Commitment;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.WorkItemAction;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Closes an iteration: what is unfinished goes on in the next plan or back to the backlog, and the report is kept. */
public class IterationClosing {

    private final IterationRepository iterations;
    private final WorkItemRepository workItems;
    private final PlannedProjects projects;
    private final IterationReports reports;
    private final Clock clock;

    public IterationClosing(
            IterationRepository iterations,
            WorkItemRepository workItems,
            PlannedProjects projects,
            IterationReports reports,
            Clock clock) {
        this.iterations = iterations;
        this.workItems = workItems;
        this.projects = projects;
        this.reports = reports;
        this.clock = clock;
    }

    /** In the transaction of the caller. */
    public void close(
            ProjectView project,
            Iteration iteration,
            Backlog backlog,
            Map<Integer, Decision> decisions,
            String person) {
        var unfinished = Scope.of(iteration, backlog).entries().stream()
                .filter(entry -> !IterationReports.finished(entry, backlog))
                .map(Scope.Entry::commitment)
                .toList();
        requireEach(unfinished, decisions);
        var report = reports.of(iteration, backlog, decisions);

        var carriedOver = decided(unfinished, decisions, Decision.CARRY_OVER);
        var returned = decided(unfinished, decisions, Decision.RETURN);
        iteration.close(numbers(carriedOver), numbers(returned), person, clock.instant());
        // Before the next plan: the project has one iteration at most that runs.
        iterations.save(iteration);
        var cancelled = new HashSet<WorkItemId>();
        live(iteration, backlog, returned).forEach(work -> workItems.update(work.id(), workItem -> {
            // It may be done since the backlog was read; then there is nothing to cancel.
            if (workItem.allowedActions().contains(WorkItemAction.CANCEL)) {
                workItem.cancel(person);
                cancelled.add(work.id());
            }
        }));
        iterations.saveReport(iteration.project(), iteration.number(), report.withCancelled(cancelled));
        if (!carriedOver.isEmpty()) {
            var next = iterations.planned(iteration.project())
                    .orElseGet(() -> Iteration.createNew(
                            iteration.project(),
                            iterations.nextIteration(iteration.project()),
                            "",
                            project.iterations().weeks(),
                            projects.capacity(project),
                            null));
            next.carryOver(
                    carriedOver.stream()
                            .map(commitment ->
                                    new Commitment(commitment.requirement(), commitment.version(), person, true))
                            .toList(),
                    reports.carried(live(iteration, backlog, carriedOver)));
            iterations.save(next);
        }
    }

    private static void requireEach(List<Commitment> unfinished, Map<Integer, Decision> decisions) {
        for (var commitment : unfinished) {
            if (decisions.get(commitment.requirement()) == null) {
                throw PlanningRefusedException.conflict(
                        "Requirement %d is not finished: decide whether it is carried over or returned to the backlog"
                                .formatted(commitment.requirement()),
                        String.valueOf(commitment.requirement()));
            }
        }
        for (var number : decisions.keySet()) {
            if (!numbers(unfinished).contains(number)) {
                throw PlanningRefusedException.conflict(
                        "There is nothing to decide about requirement %d: it is finished, or no part of the iteration"
                                .formatted(number),
                        String.valueOf(number));
            }
        }
    }

    private static List<Commitment> decided(
            List<Commitment> unfinished, Map<Integer, Decision> decisions, Decision decision) {
        return unfinished.stream()
                .filter(commitment -> decisions.get(commitment.requirement()) == decision)
                .toList();
    }

    private static List<Integer> numbers(List<Commitment> commitments) {
        return commitments.stream().map(Commitment::requirement).toList();
    }

    private static List<RequirementWork> live(Iteration iteration, Backlog backlog, List<Commitment> commitments) {
        var numbers = numbers(commitments);
        return Scope.work(iteration, backlog).stream()
                .filter(work -> work.live() && numbers.contains(work.link().requirement()))
                .toList();
    }
}
