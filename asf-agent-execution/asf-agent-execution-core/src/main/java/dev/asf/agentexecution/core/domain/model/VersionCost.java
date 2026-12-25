package dev.asf.agentexecution.core.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * What the runs of a version cost that count by the rule of {@code AgentCanaries}. {@code complete} is false if a call
 * had no known price, which {@code costUsd} leaves out.
 */
public record VersionCost(int workItems, BigDecimal costUsd, boolean complete) {

    public VersionCost {
        Objects.requireNonNull(costUsd, "costUsd must not be null");
    }

    /** Per work item; null without any. */
    public BigDecimal averageUsd() {
        return workItems == 0 ? null : costUsd.divide(BigDecimal.valueOf(workItems), 6, RoundingMode.HALF_UP);
    }
}
