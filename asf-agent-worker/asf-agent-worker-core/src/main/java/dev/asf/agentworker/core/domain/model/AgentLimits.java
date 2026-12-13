package dev.asf.agentworker.core.domain.model;

import java.time.Duration;

/**
 * {@code modelCalls} bounds the cost of a run, and {@code retries} the repeats of one model call. {@code retryDelay}
 * doubles after each failed model call. It is also the first delay before the tools are opened again, which doubles
 * up to 30 seconds.
 */
public record AgentLimits(int modelCalls, int retries, Duration retryDelay) {}
