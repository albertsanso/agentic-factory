package dev.asf.agentexecution.core;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One canary, as people see it. {@code figures} are those so far, or those at its end. What says how it ended is null
 * while it runs; {@code exceeded} is only set, and {@code endedBy} not, if it fell back.
 */
public record CanaryRecord(
        UUID id,
        String version,
        List<String> repositories,
        String status,
        Limits limits,
        Figures figures,
        String startedBy,
        Instant startedAt,
        String reason,
        boolean evaluated,
        String exceeded,
        String endedBy,
        Instant endedAt,
        String endReason) {

    /** The shares are percentages. {@code limitUsd} is the average cost of a work item. */
    public record Limits(int minWorkItems, int maxBlocked, int maxFailedRuns, BigDecimal limitUsd) {}

    /** {@code averageCostUsd} is null without a work item that counts. */
    public record Figures(
            int workItems, int blockedWorkItems, int runs, int failedRuns, BigDecimal averageCostUsd) {}
}
