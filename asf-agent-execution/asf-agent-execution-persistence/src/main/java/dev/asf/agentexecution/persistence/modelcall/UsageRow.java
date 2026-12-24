package dev.asf.agentexecution.persistence.modelcall;

import dev.asf.agentexecution.core.domain.model.RunStatus;
import java.math.BigDecimal;
import java.util.UUID;

/** A run joined with its calls and their usages; everything after {@code attempt} is null without a call. */
record UsageRow(
        UUID runId,
        String stage,
        String agentRole,
        String agentVersion,
        RunStatus status,
        int attempt,
        UUID callId,
        String model,
        Long inputTokens,
        Long cacheWrite5mTokens,
        Long cacheWrite1hTokens,
        Long cacheReadTokens,
        Long outputTokens,
        BigDecimal costUsd,
        String task) {}
