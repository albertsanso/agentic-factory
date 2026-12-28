package dev.asf.orchestrator.core;

import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Trigger;
import dev.asf.orchestrator.core.domain.model.WalkDemands;
import dev.asf.orchestrator.core.domain.model.WalkReport;
import dev.asf.orchestrator.core.domain.model.WalkReport.Kind;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Every way that work can take through a workflow that results in a change, found by giving {@link WorkflowInterpreter},
 * which also moves real work on, every trigger that is possible in a state, for each tier. A stage with tasks counts as
 * one run.
 */
public final class WorkflowWalk {

    private static final String REQUESTER = "requester";

    private final CompiledWorkflow workflow;
    private final WorkflowInterpreter interpreter;
    private final Set<String> keeping;
    private final WalkDemands demands;

    private final Map<String, WalkReport.Violation> violations = new LinkedHashMap<>();
    private final Map<String, WalkReport.Asked> asked = new LinkedHashMap<>();
    private int mostRuns;

    /** @param keeping the agent roles whose changes are kept */
    public WorkflowWalk(CompiledWorkflow workflow, Set<String> keeping, WalkDemands demands) {
        if (workflow.result() != CompiledWorkflow.Result.CHANGE) {
            throw new IllegalArgumentException("Only a workflow that results in a change can be walked");
        }
        this.workflow = workflow;
        this.interpreter = new WorkflowInterpreter(workflow);
        this.keeping = Set.copyOf(keeping);
        this.demands = demands;
    }

    private enum Phase {
        RUN,
        VERIFICATION,
        GATE,
        DELIVERED,
        BLOCKED
    }

    /** {@code checks} and {@code approved} are those that the present change has. */
    private record State(
            int stage, Phase phase, int rounds, Set<QualityCheck> checks, Set<String> approved, boolean specified) {}

    /** {@code automatic} is false where a person decides. */
    private record Step(State to, boolean automatic) {}

    public WalkReport walk() {
        for (int level = 0; level <= RiskTier.HIGHEST.level(); level++) {
            walk(new RiskTier(level));
        }
        return new WalkReport(List.copyOf(violations.values()), List.copyOf(asked.values()), mostRuns);
    }

    private void walk(RiskTier tier) {
        var start = entered(new State(0, Phase.RUN, 0, Set.of(), Set.of(), false), 0, false);
        // Breadth first, so that the way to a state is a shortest one.
        var from = new HashMap<State, State>();
        var steps = new LinkedHashMap<State, List<Step>>();
        var queue = new ArrayDeque<State>(List.of(start));
        var seen = new HashSet<State>(queue);
        while (!queue.isEmpty()) {
            var state = queue.removeFirst();
            var next = steps(state, tier);
            steps.put(state, next);
            if (state.phase() == Phase.DELIVERED) {
                delivered(state, tier, from);
            }
            for (var step : next) {
                if (seen.add(step.to())) {
                    from.put(step.to(), state);
                    queue.add(step.to());
                }
            }
        }
        dead(steps, from);
        longest(start, steps);
    }

    private List<Step> steps(State state, RiskTier tier) {
        var next = new ArrayList<Step>();
        if (state.phase() == Phase.BLOCKED) {
            return next;
        }
        var stage = workflow.stages().get(state.stage());
        var id = stage.id();
        var policy = demandedAt(tier);
        switch (state.phase()) {
            case RUN -> {
                add(next, state, new Trigger.StageSucceeded(id, tier, policy), tier, true);
                add(next, state, new Trigger.DefectsFound(id, "defects", state.rounds()), tier, true);
                add(next, state, new Trigger.StageFailed(id, "failed"), tier, true);
            }
            case VERIFICATION -> {
                for (var verdict : Trigger.Verdict.values()) {
                    add(next, state,
                            new Trigger.StageVerified(id, verdict, tier, policy, "criteria", state.rounds()), tier, true);
                }
            }
            case GATE -> {
                add(next, state, new Trigger.GateDecided(id, true), tier, false);
                add(next, state, new Trigger.GateDecided(id, false), tier, false);
            }
            case DELIVERED -> {
                // Failed checks, a review and a conflict.
                add(next, state, new Trigger.FeedbackReceived(true, state.rounds(), "checks"), tier, true);
                add(next, review(state), new Trigger.FeedbackReceived(false, 0, "review"), tier, false);
                add(next, state, new Trigger.FeedbackReceived(false, state.rounds(), "conflict"), tier, false);
            }
            case BLOCKED -> throw new IllegalStateException();
        }
        return next;
    }

    /** A review allows the full number of rework rounds again. */
    private static State review(State state) {
        return new State(state.stage(), state.phase(), 0, state.checks(), state.approved(), state.specified());
    }

    private List<String> demandedAt(RiskTier tier) {
        return demands.approvals().entrySet().stream()
                .filter(entry -> tier.atLeast(entry.getValue()))
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
    }

    private void add(List<Step> next, State state, Trigger trigger, RiskTier tier, boolean automatic) {
        // What the trigger settles stays with the change that goes on: a gate that was approved, checks that passed.
        var settled = verified(approved(state, trigger, tier), trigger);
        var to = switch (interpreter.next(trigger)) {
            case Action.StartStage(var stage) -> entered(settled, index(stage), false);
            case Action.Rework(var stage) -> entered(rounds(state, state.rounds() + 1), index(stage), true);
            // Requested changes allow the full number of rework rounds again.
            case Action.ReturnForChanges(var stage) -> entered(rounds(state, 0), index(stage), true);
            case Action.Revise(var stage, var counts) ->
                entered(rounds(state, counts ? state.rounds() + 1 : state.rounds()), index(stage), true);
            case Action.VerifyStage _ -> phase(state, Phase.VERIFICATION);
            case Action.OpenGate(var stage, var roles) -> {
                asked(tier, stage, roles);
                yield phase(settled, Phase.GATE);
            }
            case Action.Complete _ -> phase(settled, Phase.DELIVERED);
            case Action.PostReview _ -> throw new IllegalStateException("A change is never posted as a review");
            case Action.Block _ -> phase(state, Phase.BLOCKED);
        };
        next.add(new Step(to, automatic));
    }

    private State verified(State state, Trigger trigger) {
        if (!(trigger instanceof Trigger.StageVerified(var stage, var verdict, var _, var _, var _, var _))
                || verdict != Trigger.Verdict.PASSED) {
            return state;
        }
        var exit = workflow.stages().get(index(stage)).exit();
        var checks = copy(state.checks());
        checks.addAll(exit.checks());
        return new State(state.stage(), state.phase(), state.rounds(), checks, state.approved(), state.specified());
    }

    private State approved(State state, Trigger trigger, RiskTier tier) {
        if (!(trigger instanceof Trigger.GateDecided(var stageId, var approved)) || !approved) {
            return state;
        }
        var stage = workflow.stages().get(index(stageId));
        var roles = new TreeSet<>(state.approved());
        if (stage.gate() != null) {
            roles.addAll(stage.gate().rolesAt(tier));
        }
        // The demands are asked for after the last stage.
        if (stage.equals(workflow.stages().getLast())
                && (stage.gate() == null || !stage.gate().approvers().containsKey(REQUESTER))) {
            roles.addAll(demandedAt(tier));
        }
        var specified = state.specified() || roles.contains(REQUESTER);
        return new State(state.stage(), state.phase(), state.rounds(), state.checks(), roles, specified);
    }

    private State entered(State state, int stage, boolean returned) {
        var entering = workflow.stages().get(stage);
        var changes = returned || keeping.contains(entering.agentRole());
        var specified = state.specified()
                && !(entering.gate() != null && entering.gate().approvers().containsKey(REQUESTER));
        return new State(
                stage, Phase.RUN, state.rounds(), changes ? Set.of() : state.checks(),
                changes ? Set.of() : state.approved(), specified);
    }

    private static State rounds(State state, int rounds) {
        return new State(state.stage(), state.phase(), rounds, state.checks(), state.approved(), state.specified());
    }

    private static State phase(State state, Phase phase) {
        return new State(state.stage(), phase, state.rounds(), state.checks(), state.approved(), state.specified());
    }

    private static EnumSet<QualityCheck> copy(Set<QualityCheck> checks) {
        var copy = EnumSet.noneOf(QualityCheck.class);
        copy.addAll(checks);
        return copy;
    }

    private int index(CompiledWorkflow.Stage stage) {
        return workflow.stages().indexOf(stage);
    }

    private int index(String id) {
        for (int i = 0; i < workflow.stages().size(); i++) {
            if (workflow.stages().get(i).id().equals(id)) {
                return i;
            }
        }
        throw new IllegalArgumentException("No stage '%s'".formatted(id));
    }

    private void asked(RiskTier tier, CompiledWorkflow.Stage stage, List<String> roles) {
        var defined = stage.gate() == null ? List.<String>of() : stage.gate().rolesAt(tier);
        var added = roles.stream().filter(role -> !defined.contains(role)).toList();
        asked.putIfAbsent(tier.level() + "/" + stage.id(),
                new WalkReport.Asked(tier, stage.id(), defined, added));
    }

    private void delivered(State state, RiskTier tier, Map<State, State> from) {
        for (var check : demands.checks().stream().sorted().toList()) {
            if (!state.checks().contains(check)) {
                violation(Kind.CHECK, check.label(), state, from);
            }
        }
        for (var role : demandedAt(tier)) {
            if (!state.approved().contains(role)) {
                violation(Kind.APPROVAL, role, state, from);
            }
        }
        if (demands.specification() && !state.specified()) {
            violation(Kind.SPECIFICATION, null, state, from);
        }
    }

    /** States from which no delivery can be reached, other than the blocks that a person resolves. */
    private void dead(Map<State, List<Step>> steps, Map<State, State> from) {
        var before = new HashMap<State, List<State>>();
        steps.forEach((state, next) -> next.forEach(
                step -> before.computeIfAbsent(step.to(), _ -> new ArrayList<>()).add(state)));
        var leading = new HashSet<State>();
        var queue = new ArrayDeque<State>();
        steps.keySet().stream().filter(state -> state.phase() == Phase.DELIVERED).forEach(queue::add);
        leading.addAll(queue);
        while (!queue.isEmpty()) {
            for (var state : before.getOrDefault(queue.removeFirst(), List.of())) {
                if (leading.add(state)) {
                    queue.add(state);
                }
            }
        }
        steps.keySet().stream()
                .filter(state -> state.phase() != Phase.BLOCKED && !leading.contains(state))
                .findFirst()
                .ifPresent(state -> violation(Kind.NO_DELIVERY, null, state, from));
    }

    private void violation(Kind kind, String missing, State end, Map<State, State> from) {
        var key = kind + "/" + missing;
        var way = new ArrayList<String>();
        for (var state = end; state != null; state = from.get(state)) {
            if (state.phase() == Phase.RUN) {
                way.add(workflow.stages().get(state.stage()).id());
            }
        }
        Collections.reverse(way);
        var known = violations.get(key);
        if (known != null && known.way().size() <= way.size()) {
            return;
        }
        var changedBy = way.reversed().stream()
                .filter(id -> keeping.contains(workflow.stages().get(index(id)).agentRole()))
                .findFirst()
                .orElse(null);
        violations.put(key, new WalkReport.Violation(kind, missing, changedBy, way));
    }

    /** The most runs from the start, or from a decision of a person, until the next one. Such steps never circle. */
    private void longest(State start, Map<State, List<Step>> steps) {
        var runs = new HashMap<State, Integer>();
        var starts = new ArrayList<>(List.of(start));
        steps.values().forEach(next -> next.stream()
                .filter(step -> !step.automatic())
                .forEach(step -> starts.add(step.to())));
        starts.forEach(state -> mostRuns = Math.max(mostRuns, runs(state, steps, runs)));
    }

    private static int runs(State first, Map<State, List<Step>> steps, Map<State, Integer> known) {
        // Without recursion: the ways can be long.
        var stack = new ArrayDeque<State>(List.of(first));
        while (!stack.isEmpty()) {
            var state = stack.peek();
            if (known.containsKey(state)) {
                stack.pop();
                continue;
            }
            var waiting = false;
            var most = 0;
            for (var step : steps.get(state)) {
                if (!step.automatic()) {
                    continue;
                }
                var after = known.get(step.to());
                if (after == null) {
                    stack.push(step.to());
                    waiting = true;
                } else {
                    most = Math.max(most, after);
                }
            }
            if (!waiting) {
                stack.pop();
                known.put(state, most + (state.phase() == Phase.RUN ? 1 : 0));
            }
        }
        return known.get(first);
    }
}
