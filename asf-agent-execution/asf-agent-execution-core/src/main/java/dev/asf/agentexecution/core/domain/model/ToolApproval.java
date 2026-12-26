package dev.asf.agentexecution.core.domain.model;

import java.time.Instant;
import java.util.Objects;

/** Who approved the definition with this digest, when and why. */
public record ToolApproval(String digest, String by, Instant at, String reason) {

    public ToolApproval {
        Objects.requireNonNull(digest, "digest must not be null");
        Objects.requireNonNull(by, "by must not be null");
        Objects.requireNonNull(at, "at must not be null");
        Objects.requireNonNull(reason, "reason must not be null");
    }
}
