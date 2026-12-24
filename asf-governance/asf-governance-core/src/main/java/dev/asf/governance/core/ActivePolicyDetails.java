package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyVersion;
import java.util.List;

/** The active version, and the published ones that define risk classes, newest first. */
public record ActivePolicyDetails(Policy policy, List<PolicyVersion> versionsWithClasses) {

    public ActivePolicyDetails {
        versionsWithClasses = List.copyOf(versionsWithClasses);
    }
}
