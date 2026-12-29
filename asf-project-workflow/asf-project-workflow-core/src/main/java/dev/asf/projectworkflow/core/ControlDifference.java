package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.Severity;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowDifference;
import dev.asf.projectworkflow.core.domain.model.WorkflowDifference.SettingChange;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Compares a definition with the one that it is based on: each changed setting, and in words each way in which it has
 * less control. A check, gate or judging stage covers the final change if it is at or after the last stage whose agent
 * keeps its changes; rework rounds, parallel tasks and names are no control.
 */
public final class ControlDifference {

    private ControlDifference() {}

    /** @param keeping the agent roles whose changes are kept; the others only judge */
    public static WorkflowDifference of(WorkflowDefinition base, WorkflowDefinition draft, Set<String> keeping) {
        return new WorkflowDifference(changes(base, draft), lessControl(base, draft, keeping));
    }

    private static List<String> lessControl(
            WorkflowDefinition base, WorkflowDefinition draft, Set<String> keeping) {
        var less = new ArrayList<String>();
        if (base.specifies() && !draft.specifies()) {
            less.add("The gate for the specification is gone");
        }
        approvers(base, draft, keeping, less);
        checks(base, draft, keeping, less);
        judges(base, draft, keeping, less);
        iterations(base, draft, less);
        signatures(base, draft, keeping, less);
        release(base, draft, less);
        return less;
    }

    private static void release(WorkflowDefinition base, WorkflowDefinition draft, List<String> less) {
        var before = base.release();
        if (before == null) {
            return;
        }
        var after = draft.release();
        if (after == null) {
            less.add("Releases are no longer signed off");
            return;
        }
        gone(before.approvers(), after.approvers(), "release", less);
        if (before.signature() && !after.signature()) {
            less.add("The approval of a release no longer needs a signature");
        }
        if (before.auditPack() && !after.auditPack()) {
            less.add("A release no longer has an audit pack");
        }
    }

    private static void approvers(
            WorkflowDefinition base, WorkflowDefinition draft, Set<String> keeping, List<String> less) {
        var before = lowestTiers(base);
        var after = lowestTiers(draft);
        before.forEach((role, tier) -> {
            var now = after.get(role);
            if (now == null) {
                less.add("The approver role '%s' is gone".formatted(role));
                return;
            }
            if (!tier.atLeast(now)) {
                less.add("The approver role '%s' is asked from %s on, not from %s on".formatted(role, now, tier));
            }
            Predicate<Stage> asks = stage -> stage.gate() != null && stage.gate().approvers().containsKey(role);
            if (covers(base, keeping, asks) && !covers(draft, keeping, asks)) {
                less.add("The approval as '%s' comes before a stage that can change the code".formatted(role));
            }
        });
    }

    /** Without the requester, who decides about specifications only. */
    private static Map<String, RiskTier> lowestTiers(WorkflowDefinition definition) {
        var tiers = new TreeMap<String, RiskTier>();
        definition.stages().stream()
                .filter(stage -> stage.gate() != null && !stage.gate().asksRequester())
                .forEach(stage -> ProjectFloor.lower(tiers, stage.gate().approvers()));
        return tiers;
    }

    private static void checks(
            WorkflowDefinition base, WorkflowDefinition draft, Set<String> keeping, List<String> less) {
        for (var check : allChecks(base)) {
            Predicate<Stage> has = stage -> stage.exit() != null && stage.exit().checks().contains(check);
            if (draft.stages().stream().noneMatch(has)) {
                less.add("The check '%s' is gone".formatted(check));
                continue;
            }
            if (covers(base, keeping, has) && !covers(draft, keeping, has)) {
                less.add("The check '%s' comes before a stage that can change the code".formatted(check));
            }
            if (strictest(draft, has) > strictest(base, has)) {
                less.add("The check '%s' stops the work only from a higher severity on".formatted(check));
            }
        }
        var after = byId(draft);
        for (var stage : base.stages()) {
            var other = after.get(stage.id());
            if (stage.exit() != null && other != null && other.exit() != null
                    && severity(other) > severity(stage)) {
                less.add("Stage '%s': 'fail-on' is higher".formatted(stage.id()));
            }
        }
        var coverage = coverage(base);
        if (coverage != null) {
            var now = coverage(draft);
            if (now == null) {
                less.add("The minimum coverage is gone");
            } else if (now < coverage) {
                less.add("The minimum coverage is %d%%, not %d%%".formatted(now, coverage));
            }
        }
    }

    private static TreeSet<String> allChecks(WorkflowDefinition definition) {
        return definition.stages().stream()
                .filter(stage -> stage.exit() != null)
                .flatMap(stage -> stage.exit().checks().stream())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /** The lowest severity that holds a stage with the check. */
    private static int strictest(WorkflowDefinition definition, Predicate<Stage> has) {
        return definition.stages().stream().filter(has).mapToInt(ControlDifference::severity).min().orElse(0);
    }

    private static int severity(Stage stage) {
        return Severity.of(stage.exit().failOn()).orElseThrow().ordinal();
    }

    private static Integer coverage(WorkflowDefinition definition) {
        return definition.stages().stream()
                .filter(stage -> stage.exit() != null && stage.exit().minCoverage() != null)
                .map(stage -> stage.exit().minCoverage())
                .max(Integer::compare)
                .orElse(null);
    }

    private static void judges(
            WorkflowDefinition base, WorkflowDefinition draft, Set<String> keeping, List<String> less) {
        var judges = base.stages().stream()
                .map(Stage::agentRole)
                .filter(role -> !keeping.contains(role))
                .collect(Collectors.toCollection(TreeSet::new));
        for (var role : judges) {
            Predicate<Stage> judging = stage -> stage.agentRole().equals(role);
            var names = base.stages().stream().filter(judging).map(Stage::id).collect(Collectors.joining("', '"));
            if (draft.stages().stream().noneMatch(judging)) {
                less.add("The stage '%s' of the agent '%s', which only judges, is gone".formatted(names, role));
            } else if (covers(base, keeping, judging) && !covers(draft, keeping, judging)) {
                less.add("The stage '%s' of the agent '%s', which only judges, comes before a stage that can change "
                        .formatted(names, role) + "the code");
            }
        }
    }

    private static boolean covers(WorkflowDefinition definition, Set<String> keeping, Predicate<Stage> control) {
        var stages = definition.stages();
        var lastChange = IntStream.range(0, stages.size())
                .filter(i -> keeping.contains(stages.get(i).agentRole()))
                .max()
                .orElse(0);
        return stages.subList(lastChange, stages.size()).stream().anyMatch(control);
    }

    private static void iterations(WorkflowDefinition base, WorkflowDefinition draft, List<String> less) {
        var before = base.iterations();
        if (before == null) {
            return;
        }
        var after = draft.iterations();
        if (before.required() && (after == null || !after.required())) {
            less.add("Projects are no longer required to work in iterations");
        }
        gone(before.scopeApprovers(), after == null ? List.of() : after.scopeApprovers(), "scope", less);
        gone(before.changeApprovers(), after == null ? List.of() : after.changeApprovers(), "change of a scope", less);
    }

    /**
     * A gate keeps its signature if the stage of the same ID, or without one a stage of the same agent, has a gate that
     * still needs it.
     */
    private static void signatures(
            WorkflowDefinition base, WorkflowDefinition draft, Set<String> keeping, List<String> less) {
        var after = byId(draft);
        for (var stage : base.stages()) {
            if (!signs(stage)) {
                continue;
            }
            var same = after.get(stage.id());
            var kept = same != null
                    ? signs(same)
                    : draft.stages().stream()
                            .anyMatch(other -> other.agentRole().equals(stage.agentRole()) && signs(other));
            if (!kept) {
                less.add("Stage '%s': the gate no longer needs a signature".formatted(stage.id()));
            }
        }
        Predicate<Stage> signedChange = stage -> signs(stage) && !stage.gate().asksRequester();
        if (covers(base, keeping, signedChange)
                && draft.stages().stream().anyMatch(signedChange)
                && !covers(draft, keeping, signedChange)) {
            less.add("The signed approval comes before a stage that can change the code");
        }
        var before = base.iterations();
        if (before != null && before.signature() && (draft.iterations() == null || !draft.iterations().signature())) {
            less.add("The approval of a scope no longer needs a signature");
        }
    }

    private static boolean signs(Stage stage) {
        return stage.gate() != null && stage.gate().signature();
    }

    private static void gone(List<String> before, List<String> after, String of, List<String> less) {
        before.stream()
                .filter(role -> !after.contains(role))
                .forEach(role -> less.add("'%s' no longer approves a %s".formatted(role, of)));
    }

    private static Map<String, Stage> byId(WorkflowDefinition definition) {
        var stages = new LinkedHashMap<String, Stage>();
        definition.stages().forEach(stage -> stages.put(stage.id(), stage));
        return stages;
    }

    private static List<SettingChange> changes(WorkflowDefinition base, WorkflowDefinition draft) {
        var before = settings(base);
        var after = settings(draft);
        var names = new ArrayList<>(before.keySet());
        after.keySet().stream().filter(name -> !before.containsKey(name)).forEach(names::add);
        return names.stream()
                .filter(name -> !Objects.equals(before.get(name), after.get(name)))
                .map(name -> new SettingChange(name, before.get(name), after.get(name)))
                .toList();
    }

    /** Each setting that says something, by its name. */
    private static Map<String, String> settings(WorkflowDefinition definition) {
        var settings = new LinkedHashMap<String, String>();
        settings.put("stages", definition.stages().stream().map(Stage::id).collect(Collectors.joining(", ")));
        settings.put("feedback-to", definition.feedbackTo());
        var iterations = definition.iterations();
        if (iterations != null) {
            settings.put("iterations.required", String.valueOf(iterations.required()));
            settings.put("iterations.scope-approvers", String.join(", ", iterations.scopeApprovers()));
            settings.put("iterations.change-approvers", String.join(", ", iterations.changeApprovers()));
            if (iterations.signature()) {
                settings.put("iterations.signature", "true");
            }
        }
        var release = definition.release();
        if (release != null) {
            settings.put("release.approvers", String.join(", ", release.approvers()));
            if (release.signature()) {
                settings.put("release.signature", "true");
            }
            if (release.auditPack()) {
                settings.put("release.audit-pack", "true");
            }
        }
        for (var stage : definition.stages()) {
            var prefix = "stage " + stage.id() + ".";
            settings.put(prefix + "agent", stage.agentRole());
            if (stage.tasks() != null) {
                settings.put(prefix + "tasks.max-parallel", String.valueOf(stage.tasks().maxParallel()));
            }
            if (stage.rework() != null) {
                settings.put(prefix + "rework.stage", stage.rework().stage());
                settings.put(prefix + "rework.max-rounds", String.valueOf(stage.rework().maxRounds()));
            }
            gate(prefix, stage.gate(), settings);
            var exit = stage.exit();
            if (exit != null) {
                settings.put(prefix + "exit.checks", String.join(", ", exit.checks()));
                settings.put(prefix + "exit.fail-on", exit.failOn());
                if (exit.minCoverage() != null) {
                    settings.put(prefix + "exit.min-coverage", String.valueOf(exit.minCoverage()));
                }
            }
        }
        return settings;
    }

    private static void gate(String prefix, Gate gate, Map<String, String> settings) {
        if (gate == null) {
            return;
        }
        settings.put(prefix + "gate.return-to", gate.returnTo());
        if (gate.signature()) {
            settings.put(prefix + "gate.signature", "true");
        }
        new TreeMap<>(gate.approvers())
                .forEach((role, tier) -> settings.put(prefix + "gate.approvers." + role, "from " + tier));
    }
}
