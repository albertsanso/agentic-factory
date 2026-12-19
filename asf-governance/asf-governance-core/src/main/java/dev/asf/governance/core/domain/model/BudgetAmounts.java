package dev.asf.governance.core.domain.model;

import java.math.BigDecimal;

/** The budgets in US dollars of a work item and of each of its runs. Both are above zero. */
public record BudgetAmounts(BigDecimal workItemUsd, BigDecimal runUsd) {

    public BudgetAmounts {
        requireAboveZero(workItemUsd, "the budget of the work item");
        requireAboveZero(runUsd, "the budget of a run");
    }

    private static void requireAboveZero(BigDecimal amount, String name) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException(name + " must be above zero, but is " + amount);
        }
    }
}
