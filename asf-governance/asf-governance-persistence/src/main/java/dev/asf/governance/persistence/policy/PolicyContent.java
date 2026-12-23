package dev.asf.governance.persistence.policy;

import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyExample;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.RiskRules;
import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Map;

/** What a policy version says, as {@code governance.policy_version} stores it in JSON. */
record PolicyContent(RiskRules rules, Map<String, RiskTier> approvals, List<PolicyExample> examples) {

    static PolicyContent of(Policy policy) {
        return new PolicyContent(policy.rules(), policy.approvals(), policy.examples());
    }

    Policy toPolicy(PolicyVersion version) {
        return new Policy(version, rules, approvals, examples);
    }
}
