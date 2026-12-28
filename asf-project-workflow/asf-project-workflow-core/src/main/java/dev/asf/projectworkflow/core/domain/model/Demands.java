package dev.asf.projectworkflow.core.domain.model;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import java.util.Map;
import java.util.Set;

/**
 * What a delivered change must have had, whatever its workflow says: each approver role from its lowest tier on, the
 * checks that must have run, and whether a requester must have approved a specification.
 */
public record Demands(Map<String, RiskTier> approvals, Set<QualityCheck> checks, boolean specification) {

    public Demands {
        approvals = Map.copyOf(approvals);
        checks = Set.copyOf(checks);
    }
}
