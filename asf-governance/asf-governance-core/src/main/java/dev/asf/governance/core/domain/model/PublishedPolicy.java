package dev.asf.governance.core.domain.model;

import java.time.Instant;
import java.util.Objects;

/** A policy version that was published. It never changes. */
public record PublishedPolicy(Policy policy, Instant publishedAt) {

    public PublishedPolicy {
        Objects.requireNonNull(policy, "policy must not be null");
        Objects.requireNonNull(publishedAt, "publishedAt must not be null");
    }

    public PolicyVersion version() {
        return policy.version();
    }
}
