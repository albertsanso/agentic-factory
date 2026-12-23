package dev.asf.governance.core.domain.port;

import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyActivation;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.PublishedPolicy;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The published policy versions and their activations. Both are only ever added. */
public interface PolicyRepository {

    /** Stores all of these new versions, or none. */
    void add(List<Policy> policies, Instant publishedAt);

    Optional<PublishedPolicy> find(PolicyVersion version);

    /** In no particular order. */
    List<PublishedPolicy> all();

    /** Oldest first. */
    List<PolicyActivation> activations();

    /** The one that says which version is active; empty before the first. */
    Optional<PolicyActivation> latestActivation();

    /**
     * Stores the activation and publishes the events it recorded, in one transaction. False, having stored nothing, if
     * there is one with its sequence.
     */
    boolean add(PolicyActivation activation);

    /** The version that assessments follow, or empty if none was ever activated. */
    default Optional<PublishedPolicy> active() {
        return latestActivation().map(activation -> find(activation.version())
                .orElseThrow(() -> new IllegalStateException(
                        "The active policy version %s is not stored".formatted(activation.version()))));
    }
}
