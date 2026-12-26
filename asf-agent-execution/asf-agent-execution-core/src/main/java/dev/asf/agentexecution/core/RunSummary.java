package dev.asf.agentexecution.core;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One run in a list over all work. {@code workItemId} is null unless the run does the work of one; {@code subjectId} is
 * the ID that stands in its place then, of the trial, the proposal or the replay, and
 * {@code replayOf} the run that a replay repeats. {@code durationMillis} is null if it is not known,
 * and {@code costComplete} false if a call of the run had no price.
 */
public record RunSummary(
        UUID runId,
        String agentRole,
        String agentVersion,
        String stage,
        String task,
        String repository,
        String purpose,
        String status,
        UUID workItemId,
        UUID subjectId,
        Instant requestedAt,
        Instant startedAt,
        Long durationMillis,
        BigDecimal costUsd,
        boolean costComplete,
        UUID replayOf) {}
