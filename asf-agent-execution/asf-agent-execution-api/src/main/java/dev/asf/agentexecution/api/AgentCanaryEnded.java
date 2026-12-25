package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * A canary gives its version to no more work. {@code outcome} is {@code RELEASED}, {@code WITHDRAWN} or
 * {@code FELL_BACK}. Only one that fell back has a limit that it {@code exceeded} ({@code BLOCKED_WORK_ITEMS},
 * {@code FAILED_RUNS} or {@code AVERAGE_COST}), and no {@code actor}. The other figures are those at its end;
 * {@code averageCostUsd} is null if no work item counted. The reason is content, so it is not here.
 */
public record AgentCanaryEnded(
        UUID canaryId,
        String role,
        String version,
        String outcome,
        String exceeded,
        int workItems,
        int blockedWorkItems,
        int runs,
        int failedRuns,
        BigDecimal averageCostUsd,
        String actor)
        implements DomainEvent {}
