package dev.asf.agentexecution.core.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * What the work of a canary came to. A run counts if it succeeded, found defects or failed through the agent's own
 * fault and not with a question to people, and a work item if it has such a run. {@code costUsd} is what the counted runs cost.
 */
public record CanaryFigures(int workItems, int blockedWorkItems, int runs, int failedRuns, BigDecimal costUsd) {

    public static final CanaryFigures NONE = new CanaryFigures(0, 0, 0, 0, BigDecimal.ZERO);

    public CanaryFigures {
        Objects.requireNonNull(costUsd, "costUsd must not be null");
    }

    /** Per counted work item; null without any. */
    public BigDecimal averageCostUsd() {
        return workItems == 0 ? null : costUsd.divide(BigDecimal.valueOf(workItems), 6, RoundingMode.HALF_UP);
    }
}
