package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.Commitment;
import dev.asf.workmanagement.core.domain.model.Deferral;
import dev.asf.workmanagement.core.domain.model.Deferral.Reason;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.Judgment;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.model.RequirementStatus;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Chooses the scope of an iteration. What people chose stays, also if it exceeds the capacity, and so does what was
 * carried over; then come the requirements that serve the goal, by priority and number, as long as everything that they
 * depend on is finished or in the scope and they fit. Only whether one serves the goal is an agent's judgment. Pure: the
 * same input gives the same answer.
 */
public final class ScopeSelection {

    /** {@code commitments} are those of the plan with what was chosen; every other candidate has a deferral. */
    public record Selection(List<Commitment> commitments, List<Deferral> deferrals) {}

    private ScopeSelection() {}

    /** Those that a proposal is about, in the order of the backlog: without what people chose or took out. */
    static List<Requirement> candidates(Iteration iteration, Backlog backlog) {
        return backlog.ordered().stream()
                .filter(requirement -> requirement.level() != RequirementLevel.EPIC && requirement.priority() != null)
                .filter(requirement -> !iteration.removed().containsKey(requirement.number()))
                .filter(requirement -> !kept(iteration, requirement.number()))
                .filter(requirement -> backlog.status(requirement.number()) != RequirementStatus.DELIVERED)
                .filter(requirement -> !IterationPlans.busy(backlog, requirement.number()))
                .toList();
    }

    static boolean ready(Requirement requirement) {
        var content = requirement.latest().content();
        return content.repository() != null && !content.criteria().isEmpty();
    }

    private static boolean kept(Iteration iteration, int requirement) {
        return iteration.commitment(requirement).filter(ScopeSelection::byAPerson).isPresent();
    }

    private static boolean byAPerson(Commitment commitment) {
        return commitment.chosenBy() != null || commitment.carriedOver();
    }

    public static Selection select(Iteration iteration, Backlog backlog, List<Judgment> judgments) {
        var judged = judgments.stream().collect(Collectors.toMap(Judgment::requirement, Function.identity()));
        var chosen = new ArrayList<>(iteration.commitments().stream().filter(ScopeSelection::byAPerson).toList());
        var deferrals = new ArrayList<Deferral>();
        var waiting = new ArrayList<Requirement>();
        for (var candidate : candidates(iteration, backlog)) {
            var number = candidate.number();
            if (!ready(candidate)) {
                deferrals.add(new Deferral(number, Reason.NOT_READY, null, null));
            } else if (!judged.containsKey(number)) {
                deferrals.add(new Deferral(number, Reason.NOT_JUDGED, null, null));
            } else if (!judged.get(number).servesGoal()) {
                deferrals.add(new Deferral(number, Reason.GOAL, null, judged.get(number).reason()));
            } else {
                waiting.add(candidate);
            }
        }
        int workItems = chosen.stream()
                .mapToInt(commitment -> Scope.entry(commitment, backlog).left().size())
                .sum();
        var inScope = chosen.stream().map(Commitment::requirement).collect(Collectors.toCollection(HashSet::new));
        // One can wait for another that comes later in the backlog, so the first that can be decided is, again and again.
        for (var next = firstReady(waiting, inScope, backlog); next != null;
                next = firstReady(waiting, inScope, backlog)) {
            waiting.remove(next);
            var commitment = new Commitment(next.number(), next.latest().number(), null, false);
            var more = Scope.entry(commitment, backlog).left().size();
            var excess = Scope.excess(Scope.use(workItems + more, iteration.capacity()), iteration.capacity());
            if (excess.isEmpty()) {
                chosen.add(commitment);
                inScope.add(next.number());
                workItems += more;
            } else {
                deferrals.add(new Deferral(next.number(), reason(excess.getFirst()), null, null));
            }
        }
        for (var left : waiting) {
            deferrals.add(new Deferral(
                    left.number(), Reason.DEPENDENCY, missing(left, inScope, backlog).getFirst(), null));
        }
        var order = order(backlog);
        deferrals.sort((one, other) ->
                Integer.compare(order.get(one.requirement()), order.get(other.requirement())));
        return new Selection(List.copyOf(chosen), List.copyOf(deferrals));
    }

    private static Requirement firstReady(List<Requirement> waiting, Set<Integer> inScope, Backlog backlog) {
        return waiting.stream()
                .filter(candidate -> missing(candidate, inScope, backlog).isEmpty())
                .findFirst()
                .orElse(null);
    }

    /** What it depends on that is neither finished nor in the scope. */
    private static List<Integer> missing(Requirement candidate, Set<Integer> inScope, Backlog backlog) {
        return backlog.unfinishedDependencies(candidate.latest()).stream()
                .filter(number -> !inScope.contains(number))
                .toList();
    }

    private static Reason reason(Scope.Excess excess) {
        return switch (excess.resource()) {
            case REVIEW_TIME -> Reason.REVIEW_TIME;
            case AGENT_BUDGET -> Reason.AGENT_BUDGET;
        };
    }

    private static Map<Integer, Integer> order(Backlog backlog) {
        var ordered = backlog.ordered().stream().map(Requirement::number).toList();
        return ordered.stream().collect(Collectors.toMap(Function.identity(), ordered::indexOf));
    }
}
