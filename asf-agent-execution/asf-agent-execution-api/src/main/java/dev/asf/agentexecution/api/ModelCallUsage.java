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
public record ModelCallUsage(UUID callId, RunId runId, Instant answeredAt, List<Attempt> usages) {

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
