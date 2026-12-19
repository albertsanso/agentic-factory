package dev.asf.agentexecution.core.domain.model;

import java.math.BigDecimal;
import java.util.Objects;

/** What one attempt of a model call used. {@code costUsd} is null if the model had no price. */
public record ModelUsage(
        String model,
        long inputTokens,
        long cacheWrite5mTokens,
        long cacheWrite1hTokens,
        long cacheReadTokens,
        long outputTokens,
        BigDecimal costUsd) {

    public ModelUsage {
        Objects.requireNonNull(model, "model must not be null");
        if (inputTokens < 0
                || cacheWrite5mTokens < 0
                || cacheWrite1hTokens < 0
                || cacheReadTokens < 0
                || outputTokens < 0) {
            throw new IllegalArgumentException("Token counts must not be negative");
        }
        if (costUsd != null && costUsd.signum() < 0) {
            throw new IllegalArgumentException("A cost must not be negative");
        }
    }
}
