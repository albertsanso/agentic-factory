package dev.asf.workmanagement.core.domain.model;

import dev.asf.workmanagement.core.PlanningRefusedException;
import java.math.BigDecimal;

/**
 * What an iteration has, in hours of people and dollars of agents, and what a work item is expected to take of each.
 * The amounts are copied from the project when the iteration is planned.
 */
public record Capacity(
        BigDecimal reviewHours, BigDecimal agentBudgetUsd, int reviewMinutesPerWorkItem, BigDecimal costPerWorkItemUsd) {

    public Capacity {
        reviewHours = aboveZero(reviewHours, "reviewHours");
        agentBudgetUsd = aboveZero(agentBudgetUsd, "agentBudgetUsd");
        aboveZero(BigDecimal.valueOf(reviewMinutesPerWorkItem), "reviewMinutesPerWorkItem");
        costPerWorkItemUsd = aboveZero(costPerWorkItemUsd, "costPerWorkItemUsd");
    }

    private static BigDecimal aboveZero(BigDecimal amount, String field) {
        if (amount == null || amount.signum() <= 0) {
            throw PlanningRefusedException.invalid(field + " must be above zero", field);
        }
        // So that 40 and 40.00 are the same amount.
        return amount.stripTrailingZeros();
    }
}
