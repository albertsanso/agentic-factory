package dev.asf.governance.api;

import java.math.BigDecimal;

/**
 * The budgets that apply to a run and what was spent of them, in US dollars, as far as the cost is recorded. A
 * budget is used up when its cost has reached it.
 */
public record BudgetCheck(
        BigDecimal runBudgetUsd, BigDecimal runCostUsd, BigDecimal workItemBudgetUsd, BigDecimal workItemCostUsd) {}
