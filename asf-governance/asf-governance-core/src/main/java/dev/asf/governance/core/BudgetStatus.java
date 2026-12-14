package dev.asf.governance.core;

import java.math.BigDecimal;

/** The budgets that apply to a run and what was spent of them. */
public record BudgetStatus(
        BigDecimal runBudgetUsd, BigDecimal runCostUsd, BigDecimal workItemBudgetUsd, BigDecimal workItemCostUsd) {}
