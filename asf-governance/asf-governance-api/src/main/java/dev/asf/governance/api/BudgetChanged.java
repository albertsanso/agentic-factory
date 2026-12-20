package dev.asf.governance.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;

/** A person set the budgets of a work item: the amounts that now hold, and who set them. */
public record BudgetChanged(WorkItemId workItemId, BigDecimal workItemBudgetUsd, BigDecimal runBudgetUsd, String actor)
        implements DomainEvent {}
