package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.PublishedPolicy;
import dev.asf.governance.core.domain.port.PolicyRepository;
import java.util.Optional;

/** Finds a policy version by what a person wrote, which may be no version at all. */
public final class PublishedPolicies {

    private PublishedPolicies() {}

    public static Optional<PublishedPolicy> find(PolicyRepository policies, String version) {
        try {
            return policies.find(PolicyVersion.parse(version));
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }
}
