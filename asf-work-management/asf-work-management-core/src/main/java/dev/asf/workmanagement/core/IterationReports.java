package dev.asf.workmanagement.core;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.api.GateRecord;
import dev.asf.governance.api.GateRecords;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.api.VerificationRecords;
import dev.asf.workmanagement.core.IterationReport.Cost;
import dev.asf.workmanagement.core.IterationReport.Decision;
import dev.asf.workmanagement.core.domain.model.CarriedWork;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.Proposal;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Computes the report of an iteration from what other contexts know about its work, as it is now. */
public class IterationReports {

    private final RequirementRepository requirements;
    private final IterationRepository iterations;
    private final RunCosts costs;
    private final VerificationRecords verifications;
    private final StageResults results;
    private final GateRecords gates;
    private final ChangeDeliveryApi delivery;
    private final Clock clock;

    public IterationReports(
            RequirementRepository requirements,
            IterationRepository iterations,
            RunCosts costs,
            VerificationRecords verifications,
            StageResults results,
            GateRecords gates,
            ChangeDeliveryApi delivery,
            Clock clock) {
        this.requirements = requirements;
        this.iterations = iterations;
        this.costs = costs;
        this.verifications = verifications;
        this.results = results;
        this.gates = gates;
        this.delivery = delivery;
        this.clock = clock;
    }

    /** Whether nothing of a commitment is left: its work is done, and tests cover its criteria. */
    static boolean finished(Scope.Entry entry, Backlog backlog) {
        return entry.left().isEmpty()
                && backlog.works(entry.requirement().number()).open(entry.version()).isEmpty();
    }

    /** {@code decisions} has what was decided about each unfinished requirement; empty before somebody closes it. */
    public IterationReport of(Iteration iteration, Backlog backlog, Map<Integer, Decision> decisions) {
        var scope = Scope.of(iteration, backlog);
        var work = Scope.work(iteration, backlog);
        var ofWork = new Costs(work.stream().map(RequirementWork::id).toList(), iteration.carriedWork());
        var items = work.stream()
                .map(item -> new IterationReport.Work(
                        item.id(),
                        item.title(),
                        item.link().requirement(),
                        item.status(),
                        !Integer.valueOf(iteration.number()).equals(item.link().iteration()),
                        ofWork.of(item.id())))
                .toList();
        var delivered = new ArrayList<IterationReport.Delivered>();
        var open = new ArrayList<IterationReport.Open>();
        int criteria = 0;
        int covered = 0;
        for (var entry : scope.entries()) {
            var uncovered = backlog.works(entry.requirement().number()).open(entry.version());
            criteria += entry.version().criterionIds().size();
            covered += entry.version().criterionIds().size() - uncovered.size();
            var number = entry.requirement().number();
            var title = entry.version().content().title();
            if (finished(entry, backlog)) {
                delivered.add(new IterationReport.Delivered(number, entry.version().number(), title));
            } else {
                open.add(new IterationReport.Open(
                        number,
                        entry.version().number(),
                        title,
                        uncovered,
                        work.stream()
                                .filter(item -> item.link().requirement() == number && item.live())
                                .map(this::live)
                                .toList(),
                        decisions.get(number)));
            }
        }
        var estimate = scope.use();
        return new IterationReport(
                delivered,
                open,
                criteria,
                covered,
                work.stream().flatMap(item -> findings(item.id())).toList(),
                new Cost(estimate.costUsd(), true),
                items.stream().map(IterationReport.Work::cost).reduce(Cost.NONE, Cost::plus),
                planning(iteration),
                review(iteration, work, estimate.reviewHours()),
                items,
                unplanned(iteration));
    }

    /** What the proposals of the agent for this iteration cost. */
    Cost planning(Iteration iteration) {
        var ids = iterations.proposals(iteration.project(), iteration.number()).stream()
                .map(Proposal::id)
                .toList();
        if (ids.isEmpty()) {
            return Cost.NONE;
        }
        var found = new Costs(ids, List.of());
        return ids.stream().map(found::of).reduce(Cost.NONE, Cost::plus);
    }

    private IterationReport.LiveWork live(RequirementWork item) {
        return new IterationReport.LiveWork(
                item.id(),
                item.title(),
                item.status(),
                delivery.find(item.id()).map(view -> view.url()).orElse(null));
    }

    /** Those of the factory's own checks that nobody accepted, and those of the last reports of the agents. */
    private Stream<IterationReport.Finding> findings(WorkItemId id) {
        var checks = verifications.latest(id).stream()
                .flatMap(record -> record.findings().stream())
                .filter(finding -> finding.acceptedBy() == null)
                .map(finding -> new IterationReport.Finding(
                        id, null, finding.severity().label(), finding.path(), finding.problem()));
        var agents = results.agentReports(id).stream()
                .flatMap(report -> report.findings().stream()
                        .map(finding -> new IterationReport.Finding(
                                id, report.agentRole(), finding.severity(), finding.path(), finding.problem())));
        return Stream.concat(checks, agents);
    }

    /** Decisions from before the iteration belong to the one that the work came from. */
    private IterationReport.Review review(
            Iteration iteration, List<RequirementWork> work, BigDecimal estimatedHours) {
        int decisions = 0;
        // In whole minutes only at the end, or many short waits would count as none.
        var waited = Duration.ZERO;
        for (var item : work) {
            for (var gate : gates.find(item.id()).map(GateRecord::gates).orElse(List.of())) {
                var during = gate.decisions().stream()
                        .map(GateRecord.Decision::decidedAt)
                        .filter(at -> !at.isBefore(iteration.startedAt()))
                        .toList();
                decisions += during.size();
                waited = during.stream()
                        .max(Comparator.naturalOrder())
                        .map(last -> Duration.between(gate.openedAt(), last))
                        .map(waited::plus)
                        .orElse(waited);
            }
        }
        return new IterationReport.Review(estimatedHours, decisions, waited.toMinutes());
    }

    private List<IterationReport.Unplanned> unplanned(Iteration iteration) {
        var until = iteration.endedAt() == null ? clock.instant() : iteration.endedAt();
        var found = requirements.unplanned(iteration.project(), iteration.startedAt(), until);
        var cost = new Costs(found.stream().map(UnplannedWork::id).toList(), List.of());
        return found.stream()
                .map(item -> new IterationReport.Unplanned(
                        item.id(), item.title(), item.requester(), item.urgentReason(), item.status(),
                        cost.of(item.id())))
                .toList();
    }

    /** What the work items cost so far, in dollars, for those that go on in the next iteration. */
    List<CarriedWork> carried(List<RequirementWork> work) {
        var known = costs.ofWorkItems(work.stream().map(RequirementWork::id).toList());
        return work.stream()
                .map(item -> new CarriedWork(
                        item.id(),
                        known.containsKey(item.id()) ? known.get(item.id()).costUsd() : BigDecimal.ZERO))
                .toList();
    }

    /** One lookup for all of them; what a work item cost before it joined is taken off. */
    private final class Costs {

        private final Map<WorkItemId, RunCosts.Cost> total;
        private final Map<WorkItemId, BigDecimal> before;

        Costs(List<WorkItemId> ids, List<CarriedWork> carried) {
            this.total = costs.ofWorkItems(ids);
            this.before = carried.stream().collect(Collectors.toMap(CarriedWork::workItem, CarriedWork::costUsd));
        }

        /** Work without runs cost nothing yet. */
        Cost of(WorkItemId id) {
            var found = total.get(id);
            return found == null
                    ? Cost.NONE
                    : new Cost(
                            found.costUsd().subtract(before.getOrDefault(id, BigDecimal.ZERO)), found.complete());
        }
    }
}
