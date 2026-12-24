package dev.asf.governance.core.domain.port;

import dev.asf.governance.core.domain.model.AssessedFile;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyDecision;
import java.util.List;

/** Evaluates a policy. The same policy and files always give the same decision. */
public interface PolicyEngine {

    /**
     * @param riskClass that of the project, or null for none; the policy must define it
     */
    PolicyDecision decide(Policy policy, String riskClass, List<AssessedFile> files);
}
