package dev.asf.projectworkflow.core;

import dev.asf.governance.api.PolicyDemands;
import dev.asf.governance.api.PolicyDemands.RiskClass;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.core.domain.model.Demands;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

/** What applies to a project whatever it adds: the policy, its risk class and its workflow version together. */
public final class ProjectFloor {

    private ProjectFloor() {}

    /** What the policy and the class, which can be null, demand of a delivered change, whatever its workflow says. */
    public static Demands demands(PolicyDemands policy, RiskClass riskClass) {
        return new Demands(
                ofPolicy(policy, riskClass),
                riskClass == null ? Set.of() : riskClass.checks(),
                riskClass != null && riskClass.specification());
    }

    /** Each approver role with the lowest tier from which any of them requires it. {@code riskClass} can be null. */
    static SortedMap<String, RiskTier> approvals(
            PolicyDemands policy, RiskClass riskClass, WorkflowDefinition workflow) {
        var approvals = ofPolicy(policy, riskClass);
        for (var stage : workflow.stages()) {
            if (stage.gate() != null) {
                lower(approvals, stage.gate().approvers());
            }
        }
        // They are always known, and decide about specifications only.
        approvals.remove(Gate.REQUESTER);
        return approvals;
    }

    /** The approvals that every workflow gets after its last stage. */
    static SortedMap<String, RiskTier> ofPolicy(PolicyDemands policy, RiskClass riskClass) {
        var approvals = new TreeMap<>(policy.approvals());
        if (riskClass != null) {
            lower(approvals, riskClass.approvals());
        }
        return approvals;
    }

    static void lower(Map<String, RiskTier> approvals, Map<String, RiskTier> others) {
        others.forEach((role, tier) ->
                approvals.merge(role, tier, (one, other) -> one.atLeast(other) ? other : one));
    }

    /** What the class demands of a workflow and this version lacks, in words; empty if it fits. */
    public static List<String> lacking(RiskClass riskClass, WorkflowDefinition workflow) {
        var lacking = new ArrayList<String>();
        var first = workflow.stages().getFirst();
        if (riskClass.specification() && (first.gate() == null || !first.gate().asksRequester())) {
            lacking.add("The risk class '%s' requires an approved specification, and %s has no gate for one"
                    .formatted(riskClass.name(), workflow.ref()));
        }
        for (var check : riskClass.checks().stream().sorted().toList()) {
            if (workflow.stages().stream()
                    .noneMatch(stage -> stage.exit() != null && stage.exit().checks().contains(check.label()))) {
                lacking.add("The risk class '%s' requires the check '%s', and no stage of %s has it"
                        .formatted(riskClass.name(), check.label(), workflow.ref()));
            }
        }
        return lacking;
    }

    /** Whether work of this version is judged by end-to-end tests. */
    static boolean needsEndToEnd(WorkflowDefinition workflow) {
        return workflow.stages().stream()
                .anyMatch(stage -> stage.exit() != null
                        && stage.exit().checks().contains(QualityCheck.END_TO_END.label()));
    }

    /** Whether work of this version is judged by the coverage of its tests. */
    static boolean needsCoverage(WorkflowDefinition workflow) {
        return workflow.stages().stream()
                .anyMatch(stage -> stage.exit() != null
                        && (stage.exit().minCoverage() != null
                                || stage.exit().checks().contains(QualityCheck.COVERAGE_GAIN.label())));
    }
}
