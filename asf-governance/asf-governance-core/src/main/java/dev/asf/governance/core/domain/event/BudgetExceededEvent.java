package dev.asf.governance.core.domain.event;

import dev.asf.governance.core.domain.model.BudgetScope;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

public class BudgetExceededEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final RunId runId;
    private final BudgetScope scope;
    private final BigDecimal budgetUsd;
    private final BigDecimal costUsd;

    private BudgetExceededEvent(
            WorkItemId workItemId, RunId runId, BudgetScope scope, BigDecimal budgetUsd, BigDecimal costUsd) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.runId = runId;
        this.scope = scope;
        this.budgetUsd = budgetUsd;
        this.costUsd = costUsd;
    }

    public static BudgetExceededEvent of(
            WorkItemId workItemId, RunId runId, BudgetScope scope, BigDecimal budgetUsd, BigDecimal costUsd) {
        return new BudgetExceededEvent(workItemId, runId, scope, budgetUsd, costUsd);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public BudgetScope scope() {
        return scope;
    }

    public BigDecimal budgetUsd() {
        return budgetUsd;
    }

    public BigDecimal costUsd() {
        return costUsd;
    }
}
