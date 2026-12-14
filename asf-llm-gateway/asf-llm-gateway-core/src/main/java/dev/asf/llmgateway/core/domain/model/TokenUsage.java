package dev.asf.llmgateway.core.domain.model;

/**
 * What one model that attempted a call used, as the provider reports it. {@code inputTokens} are those that no
 * cache served or took; writes that the cache keeps for five minutes and for an hour have different prices.
 */
public record TokenUsage(
        String model,
        long inputTokens,
        long cacheWrite5mTokens,
        long cacheWrite1hTokens,
        long cacheReadTokens,
        long outputTokens) {}
