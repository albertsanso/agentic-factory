package dev.asf.governance.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** A person set the budgets of a work item. Other contexts see it as {@code BudgetChanged}. */
public class BudgetChangedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final BigDecimal workItemUsd;
    private final BigDecimal runUsd;
    private final String actor;

    private BudgetChangedEvent(WorkItemId workItemId, BigDecimal workItemUsd, BigDecimal runUsd, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.workItemUsd = workItemUsd;
        this.runUsd = runUsd;
        this.actor = Objects.requireNonNull(actor, "actor must not be null");
    }

    public static BudgetChangedEvent of(WorkItemId workItemId, BigDecimal workItemUsd, BigDecimal runUsd, String actor) {
        return new BudgetChangedEvent(workItemId, workItemUsd, runUsd, actor);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public BigDecimal workItemUsd() {
        return workItemUsd;
    }

    public BigDecimal runUsd() {
        return runUsd;
    }

    public String actor() {
        return actor;
    }
}
