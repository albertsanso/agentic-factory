package dev.asf.projectworkflow.core;

import java.math.BigDecimal;

/**
 * How a project is to iterate, as somebody entered it: {@code mode} is {@code timeboxed}, which needs the amounts, or
 * {@code continuous}, which has none. {@code costPerWorkItemUsd} may be left out for the budget of a work item.
 */
public record ProposedIterations(
        String mode,
        Integer weeks,
        BigDecimal reviewHours,
        BigDecimal agentBudgetUsd,
        Integer reviewMinutesPerWorkItem,
        BigDecimal costPerWorkItemUsd) {

    public static final String TIMEBOXED = "timeboxed";
    public static final String CONTINUOUS = "continuous";
}
