package dev.asf.agentworker.core.domain.model;

import java.time.Duration;

/** {@code modelCalls} bounds the cost of a run; {@code retryDelay} doubles after each failed model call. */
public record AgentLimits(int modelCalls, int retries, Duration retryDelay) {}
