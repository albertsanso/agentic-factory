package dev.asf.projectworkflow.core.domain.model;

import java.math.BigDecimal;

/** The budgets in US dollars of the new work of a project. One that is null follows the default of the factory. */
public record ProjectBudget(BigDecimal workItemUsd, BigDecimal runUsd) {

    public static final ProjectBudget DEFAULTS = new ProjectBudget(null, null);

    public ProjectBudget {
        requireAboveZero(workItemUsd, "of a work item");
        requireAboveZero(runUsd, "of a run");
        // So that 40 and 40.00 are the same budget.
        workItemUsd = workItemUsd == null ? null : workItemUsd.stripTrailingZeros();
        runUsd = runUsd == null ? null : runUsd.stripTrailingZeros();
    }

    private static void requireAboveZero(BigDecimal amount, String what) {
        if (amount != null && amount.signum() <= 0) {
            throw new IllegalArgumentException("The budget %s must be above zero".formatted(what));
        }
    }
}
