package dev.asf.governance.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;

/** A run asked for a model call and a budget was used up. {@code scope} says which of the two. */
public record BudgetExceeded(
        WorkItemId workItemId, RunId runId, BudgetScope scope, BigDecimal budgetUsd, BigDecimal costUsd)
        implements DomainEvent {}
