package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One model call of a run that the provider answered. The caller makes {@code callId} and repeats it when it
 * reports the call again.
 */
public record ModelCallUsage(
        UUID callId, RunId runId, Instant answeredAt, List<Attempt> usages, List<Redaction> redactions) {

    /** A report from a gateway that does not name redactions has none. */
    public ModelCallUsage {
        redactions = redactions == null ? List.of() : List.copyOf(redactions);
    }

    public ModelCallUsage(UUID callId, RunId runId, Instant answeredAt, List<Attempt> usages) {
        this(callId, runId, answeredAt, usages, List.of());
    }

    /**
     * Something that was replaced by a placeholder before the call left the factory, never its value.
     * {@code place} is the ID of the tool call whose result held it, or {@code prompt}.
     */
    public record Redaction(String place, String kind) {}

    /**
     * What one model that attempted the call used. {@code inputTokens} are those that no cache served or took.
     * {@code costUsd} is null if the model had no price.
     */
    public record Attempt(
            String model,
            long inputTokens,
            long cacheWrite5mTokens,
            long cacheWrite1hTokens,
            long cacheReadTokens,
            long outputTokens,
            BigDecimal costUsd) {}
}
