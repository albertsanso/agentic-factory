package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Objects;

/**
 * What one role did in one work item. Runs, their cost and their time are those that count by the rule of
 * {@code AgentCanaries}; {@code untimedRuns} are those of them whose time is not known, as they ended before it was kept.
 */
public record RoleWork(
        WorkItemId workItemId,
        int runs,
        BigDecimal costUsd,
        boolean costComplete,
        Duration runTime,
        int untimedRuns) {

    public RoleWork {
        Objects.requireNonNull(workItemId, "workItemId must not be null");
        Objects.requireNonNull(costUsd, "costUsd must not be null");
        Objects.requireNonNull(runTime, "runTime must not be null");
    }
}
