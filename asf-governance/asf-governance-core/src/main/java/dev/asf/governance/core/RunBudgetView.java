package dev.asf.governance.core;

import java.math.BigDecimal;

/** What a run may cost and what it has. {@code costComplete} is false if a model call of it had no price. */
public record RunBudgetView(BigDecimal runBudgetUsd, BigDecimal costUsd, boolean costComplete) {}
