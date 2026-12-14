package dev.asf.governance.core;

import java.math.BigDecimal;

/**
 * The budgets of a work item with its cost so far. {@code costComplete} is false if a model had no price.
 * {@code leftUsd} is what is left of the budget of the work item, and never below zero.
 */
public record BudgetView(
        BigDecimal workItemBudgetUsd,
        BigDecimal runBudgetUsd,
        BigDecimal costUsd,
        boolean costComplete,
        BigDecimal leftUsd) {}
