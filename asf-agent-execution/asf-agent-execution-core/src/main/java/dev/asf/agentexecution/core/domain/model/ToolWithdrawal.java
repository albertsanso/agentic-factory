package dev.asf.agentexecution.core.domain.model;

import java.time.Instant;
import java.util.Objects;

/** Who withdrew an approval, when and why. */
public record ToolWithdrawal(String by, Instant at, String reason) {

    public ToolWithdrawal {
        Objects.requireNonNull(by, "by must not be null");
        Objects.requireNonNull(at, "at must not be null");
        Objects.requireNonNull(reason, "reason must not be null");
    }
}
