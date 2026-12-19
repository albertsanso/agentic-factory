package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RiskTier;
import java.util.Objects;

/** The tier that an agent thinks a change needs, and why. It can only raise the tier that rules compute. */
public record RiskClaim(RiskTier tier, String reason) {

    public RiskClaim {
        Objects.requireNonNull(tier, "tier must not be null");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A risk claim needs a reason");
        }
    }
}
