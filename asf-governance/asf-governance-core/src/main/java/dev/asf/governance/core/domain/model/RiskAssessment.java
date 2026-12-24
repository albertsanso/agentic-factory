package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * The tier of the change of a work item after one run succeeded, and the roles that the policy and the project require at it. It does
 * not change afterwards. {@code policyVersion} is null for one from before policies had versions, which requires no role.
 * {@code riskClass} is that of the project at that time, or null for none.
 */
public record RiskAssessment(
        RunId runId,
        WorkItemId workItemId,
        Risk risk,
        PolicyVersion policyVersion,
        String riskClass,
        List<String> requiredRoles,
        Instant assessedAt) {

    public RiskAssessment {
        Objects.requireNonNull(runId, "runId must not be null");
        Objects.requireNonNull(workItemId, "workItemId must not be null");
        Objects.requireNonNull(risk, "risk must not be null");
        requiredRoles = List.copyOf(requiredRoles);
        Objects.requireNonNull(assessedAt, "assessedAt must not be null");
    }

    public RiskTier tier() {
        return risk.tier();
    }
}
