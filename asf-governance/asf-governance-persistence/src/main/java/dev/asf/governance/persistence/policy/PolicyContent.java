package dev.asf.governance.persistence.policy;

import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyExample;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.RiskRules;
import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * What a policy version says apart from its risk classes, as {@code governance.policy_version.content} stores it in
 * JSON. The previous release reads it too, so whatever is about a class is in {@link RiskClassContent}.
 */
record PolicyContent(RiskRules rules, Map<String, RiskTier> approvals, List<StoredExample> examples) {

    static PolicyContent of(Policy policy) {
        return new PolicyContent(
                policy.rules(),
                policy.approvals(),
                policy.examples().stream()
                        .filter(example -> example.riskClass() == null)
                        .map(StoredExample::of)
                        .toList());
    }

    /** {@code classes} is null for a version without any. */
    Policy toPolicy(PolicyVersion version, RiskClassContent classes) {
        var ofClasses = classes == null ? new RiskClassContent(List.of(), List.of()) : classes;
        return new Policy(
                version,
                rules,
                approvals,
                ofClasses.classes().stream().map(RiskClassContent.StoredClass::toRiskClass).toList(),
                Stream.concat(
                                examples.stream().map(example -> example.toExample(null)),
                                ofClasses.examples().stream()
                                        .map(example -> example.example().toExample(example.riskClass())))
                        .toList());
    }

    record StoredExample(String name, List<String> files, int lines, RiskTier tier, Set<String> approvals) {

        static StoredExample of(PolicyExample example) {
            return new StoredExample(
                    example.name(), example.files(), example.lines(), example.tier(), example.approvals());
        }

        PolicyExample toExample(String riskClass) {
            return new PolicyExample(name, files, lines, riskClass, tier, approvals);
        }
    }
}
