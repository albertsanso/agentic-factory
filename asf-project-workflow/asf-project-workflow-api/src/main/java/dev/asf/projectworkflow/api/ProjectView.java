package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import java.math.BigDecimal;
import java.util.Map;

/**
 * What other contexts need of a project. {@code workflow} is the version that a new intent follows, and
 * {@code approvals} the roles that a change needs besides those of the policy, each with its lowest tier.
 * {@code riskClass} is null for the default project, and a budget that is null is the default of the factory.
 */
public record ProjectView(
        String key,
        String name,
        String riskClass,
        WorkflowRef workflow,
        BigDecimal workItemBudgetUsd,
        BigDecimal runBudgetUsd,
        Map<String, RiskTier> approvals) {

    /** The key of the project of everything that has no other one. */
    public static final String DEFAULT = "default";

    public ProjectView {
        approvals = Map.copyOf(approvals);
    }
}
