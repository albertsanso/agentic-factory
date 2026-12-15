package dev.asf.projectworkflow.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.Map;

/**
 * What people decide after a stage: {@code approvers} holds each approver role with the lowest tier from which
 * it is required, and requested changes return to {@code returnTo}.
 */
public record Gate(String returnTo, Map<String, RiskTier> approvers) {

    public Gate {
        approvers = Map.copyOf(approvers);
    }
}
