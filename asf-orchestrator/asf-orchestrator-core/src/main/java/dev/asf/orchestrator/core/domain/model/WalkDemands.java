package dev.asf.orchestrator.core.domain.model;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import java.util.Map;
import java.util.Set;

/**
 * What a delivered change must have had, whatever the workflow says: {@code approvals} has each approver role with the
 * lowest tier from which it is required, {@code checks} those that must have run, and {@code specification} whether a
 * requester must have approved one.
 */
public record WalkDemands(Map<String, RiskTier> approvals, Set<QualityCheck> checks, boolean specification) {

    public static final WalkDemands NONE = new WalkDemands(Map.of(), Set.of(), false);

    public WalkDemands {
        approvals = Map.copyOf(approvals);
        checks = Set.copyOf(checks);
    }
}
