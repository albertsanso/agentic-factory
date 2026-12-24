package dev.asf.governance.api;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What the active policy version asks of projects: the approver roles of every change with their lowest tiers, and its
 * risk classes. {@code versionsWithClasses} are the published versions that define any, newest first.
 */
public record PolicyDemands(
        String version, Map<String, RiskTier> approvals, List<RiskClass> classes, List<String> versionsWithClasses) {

    public PolicyDemands {
        approvals = Map.copyOf(approvals);
        classes = List.copyOf(classes);
        versionsWithClasses = List.copyOf(versionsWithClasses);
    }

    /** What a class asks for besides {@link #approvals()}, which always apply. */
    public record RiskClass(
            String name, Map<String, RiskTier> approvals, boolean specification, Set<QualityCheck> checks) {

        public RiskClass {
            approvals = Map.copyOf(approvals);
            checks = Set.copyOf(checks);
        }
    }

    public Optional<RiskClass> riskClass(String name) {
        return classes.stream().filter(riskClass -> riskClass.name().equals(name)).findFirst();
    }
}
