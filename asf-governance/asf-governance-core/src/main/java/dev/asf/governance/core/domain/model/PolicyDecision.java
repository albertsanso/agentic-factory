package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Objects;

/** What a policy says about a change: its tier with the reasons, and the roles that must approve it at least. */
public record PolicyDecision(RiskTier tier, List<RiskReason> reasons, List<String> requiredRoles) {

    public PolicyDecision {
        Objects.requireNonNull(tier, "tier must not be null");
        reasons = List.copyOf(reasons);
        requiredRoles = List.copyOf(requiredRoles);
    }
}
