package dev.asf.projectworkflow.core;

import dev.asf.agentexecution.api.RunCosts.Cost;
import dev.asf.governance.api.RecordedRisks.Recorded;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * What a draft and the version that it is based on would have meant for work items that ended, computed from what was
 * recorded about them. No agent runs, so it says nothing about how well agents do in the new process.
 *
 * @param sample how many work items it rests on
 * @param withoutAssessment those of which nobody can say who would have been asked
 * @param scrutiny those of which other people would have been asked
 * @param blocked those that needed more rework rounds than the draft allows
 * @param estimate null without work
 */
public record RecentComparison(
        int sample,
        int withoutAssessment,
        List<Scrutiny> scrutiny,
        List<String> checksAdded,
        List<String> checksRemoved,
        List<Blocked> blocked,
        Estimate estimate) {

    /** One work item. {@code less} says that somebody who was to be asked with the base would not be. */
    public record Scrutiny(WorkItemId workItemId, List<String> before, List<String> after, boolean less) {}

    public record Blocked(WorkItemId workItemId, int rounds, int allowed) {}

    /**
     * The cost of a work item, estimated from the average cost of a stage of each agent in the sample. It is a lower
     * bound if an agent of a stage did no work in the sample, or a call had no price.
     */
    public record Estimate(
            BigDecimal baseUsd, BigDecimal draftUsd, boolean lowerBound, List<String> rolesWithoutWork,
            boolean unpriced) {}

    /** What is recorded about one work item; {@code risk} is null if it was never assessed. */
    public record Sampled(WorkItemId id, Recorded risk, int rounds, Map<String, Cost> costs) {}

    public static RecentComparison of(WorkflowDefinition base, WorkflowDefinition draft, List<Sampled> sample) {
        var scrutiny = new ArrayList<Scrutiny>();
        var blocked = new ArrayList<Blocked>();
        var allowed = rounds(draft);
        for (var item : sample) {
            if (item.risk() != null) {
                var before = asked(base, item.risk());
                var after = asked(draft, item.risk());
                if (!before.equals(after)) {
                    scrutiny.add(new Scrutiny(item.id(), before, after, !after.containsAll(before)));
                }
            }
            if (item.rounds() > allowed) {
                blocked.add(new Blocked(item.id(), item.rounds(), allowed));
            }
        }
        var baseChecks = checks(base);
        var draftChecks = checks(draft);
        return new RecentComparison(
                sample.size(),
                (int) sample.stream().filter(item -> item.risk() == null).count(),
                List.copyOf(scrutiny),
                draftChecks.stream().filter(check -> !baseChecks.contains(check)).toList(),
                baseChecks.stream().filter(check -> !draftChecks.contains(check)).toList(),
                List.copyOf(blocked),
                sample.isEmpty() ? null : estimate(base, draft, sample));
    }

    /** By the gates of the definition and, after its last stage, what the policy required of this change. */
    private static List<String> asked(WorkflowDefinition definition, Recorded risk) {
        var roles = new TreeSet<>(risk.requiredRoles());
        definition.stages().stream()
                .map(Stage::gate)
                .filter(Objects::nonNull)
                .flatMap(gate -> gate.approvers().entrySet().stream())
                .filter(entry -> risk.tier().atLeast(entry.getValue()))
                .forEach(entry -> roles.add(entry.getKey()));
        roles.remove(Gate.REQUESTER);
        return List.copyOf(roles);
    }

    private static TreeSet<String> checks(WorkflowDefinition definition) {
        var checks = new TreeSet<String>();
        definition.stages().stream()
                .filter(stage -> stage.exit() != null)
                .forEach(stage -> checks.addAll(stage.exit().checks()));
        return checks;
    }

    private static int rounds(WorkflowDefinition definition) {
        return definition.stages().stream()
                .filter(stage -> stage.rework() != null)
                .mapToInt(stage -> stage.rework().maxRounds())
                .max()
                .orElse(0);
    }

    private static Estimate estimate(WorkflowDefinition base, WorkflowDefinition draft, List<Sampled> sample) {
        var missing = new TreeSet<String>();
        var baseUsd = cost(base, base, sample, missing);
        var draftUsd = cost(draft, base, sample, missing);
        var unpriced = sample.stream().anyMatch(item -> item.costs().values().stream().anyMatch(c -> !c.complete()));
        return new Estimate(
                baseUsd, draftUsd, unpriced || !missing.isEmpty(), List.copyOf(missing), unpriced);
    }

    /**
     * Added up over the stages: what a work item cost with an agent, on average, shared over the stages that the base
     * has with it.
     */
    private static BigDecimal cost(
            WorkflowDefinition definition, WorkflowDefinition base, List<Sampled> sample, TreeSet<String> missing) {
        var total = BigDecimal.ZERO;
        for (var stage : definition.stages()) {
            var role = stage.agentRole();
            var worked = sample.stream()
                    .map(item -> item.costs().get(role))
                    .filter(Objects::nonNull)
                    .toList();
            if (worked.isEmpty()) {
                missing.add(role);
                continue;
            }
            var stages = base.stages().stream().filter(other -> other.agentRole().equals(role)).count();
            var sum = worked.stream().map(Cost::costUsd).reduce(BigDecimal.ZERO, BigDecimal::add);
            total = total.add(sum.divide(
                    BigDecimal.valueOf(worked.size() * Math.max(1, stages)), 4, RoundingMode.HALF_UP));
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }
}
