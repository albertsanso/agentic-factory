package dev.asf.governance.persistence.policy;

import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.RiskClass;
import dev.asf.governance.persistence.policy.PolicyContent.StoredExample;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The risk classes of a policy version, as {@code governance.policy_version.risk_classes} stores them in JSON. */
record RiskClassContent(List<StoredClass> classes, List<ExampleOfClass> examples) {

    static RiskClassContent of(Policy policy) {
        return new RiskClassContent(
                policy.classes().stream().map(StoredClass::of).toList(),
                policy.examples().stream()
                        .filter(example -> example.riskClass() != null)
                        .map(example -> new ExampleOfClass(example.riskClass(), StoredExample.of(example)))
                        .toList());
    }

    record StoredClass(
            String name, Map<String, RiskTier> approvals, boolean specification, Set<QualityCheck> checks) {

        static StoredClass of(RiskClass riskClass) {
            return new StoredClass(
                    riskClass.name(), riskClass.approvals(), riskClass.specification(), riskClass.checks());
        }

        RiskClass toRiskClass() {
            return new RiskClass(name, approvals, specification, checks);
        }
    }

    record ExampleOfClass(String riskClass, StoredExample example) {}
}
