package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.PolicyVersion;
import java.time.Instant;
import java.util.List;

/** The published policy versions, newest first, and the active one. */
public record PolicyVersions(PolicyVersion active, List<Published> versions) {

    public PolicyVersions {
        versions = List.copyOf(versions);
    }

    public record Published(PolicyVersion version, Instant publishedAt) {}
}
