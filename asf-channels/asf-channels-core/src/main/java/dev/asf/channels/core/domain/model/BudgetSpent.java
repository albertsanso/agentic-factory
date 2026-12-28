package dev.asf.channels.core.domain.model;

import dev.asf.governance.api.BudgetScope;
import java.math.BigDecimal;

/** A budget that is used up, and what was spent of it. */
public record BudgetSpent(BudgetScope scope, BigDecimal budgetUsd, BigDecimal costUsd) {}
