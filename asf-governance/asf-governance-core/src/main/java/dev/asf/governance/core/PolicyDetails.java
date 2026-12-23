package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.Policy;
import java.time.Instant;
import java.util.List;

/** A published policy version, with the patterns that every version must have in a rule of tier 3. */
public record PolicyDetails(Policy policy, Instant publishedAt, boolean active, List<String> mandatoryPaths) {

    public PolicyDetails {
        mandatoryPaths = List.copyOf(mandatoryPaths);
    }
}
