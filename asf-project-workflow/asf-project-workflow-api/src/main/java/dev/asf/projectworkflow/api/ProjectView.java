package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import java.math.BigDecimal;
import java.util.Map;

/**
 * What other contexts need of a project. {@code workflow} is the version that a new intent follows, and
 * {@code approvals} the roles that a change needs besides those of the policy, each with its lowest tier.
 * {@code riskClass} is null for the default project, and a budget that is null is the default of the factory.
 * {@code iterations} is null for continuous flow, and {@code automaticMerge} where people merge everything, as in
 * the default project.
 */
public record ProjectView(
        String key,
        String name,
        String riskClass,
        WorkflowRef workflow,
        BigDecimal workItemBudgetUsd,
        BigDecimal runBudgetUsd,
        Map<String, RiskTier> approvals,
        Iterations iterations,
        AutomaticMerge automaticMerge) {

    /** The key of the project of everything that has no other one. */
    public static final String DEFAULT = "default";

    public ProjectView {
        approvals = Map.copyOf(approvals);
    }

    /** One in which people merge everything. */
    public ProjectView(
            String key,
            String name,
            String riskClass,
            WorkflowRef workflow,
            BigDecimal workItemBudgetUsd,
            BigDecimal runBudgetUsd,
            Map<String, RiskTier> approvals,
            Iterations iterations) {
        this(key, name, riskClass, workflow, workItemBudgetUsd, runBudgetUsd, approvals, iterations, null);
    }

    /** One with continuous flow. */
    public ProjectView(
            String key,
            String name,
            String riskClass,
            WorkflowRef workflow,
            BigDecimal workItemBudgetUsd,
            BigDecimal runBudgetUsd,
            Map<String, RiskTier> approvals) {
        this(key, name, riskClass, workflow, workItemBudgetUsd, runBudgetUsd, approvals, (Iterations) null);
    }

    /** Up to which tier changes merge without a person, and the share of those merges that people review, in percent. */
    public record AutomaticMerge(int highestTier, int reviewShare) {}

    /**
     * How the project plans its iterations. {@code required} says that its workflow asks for them, so that other work
     * needs a reason. {@code costPerWorkItemUsd} is null for the budget of a work item.
     */
    public record Iterations(
            boolean required,
            int weeks,
            BigDecimal reviewHours,
            BigDecimal agentBudgetUsd,
            int reviewMinutesPerWorkItem,
            BigDecimal costPerWorkItemUsd) {}
}
