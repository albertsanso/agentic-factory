package dev.asf.governance.core.application.setbudget;

import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Sets both budgets of a work item. Fails with a {@code BudgetRejection}. */
public class SetBudgetCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final BigDecimal workItemBudgetUsd;
    private final BigDecimal runBudgetUsd;

    public SetBudgetCommand(WorkItemId workItemId, BigDecimal workItemBudgetUsd, BigDecimal runBudgetUsd) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.workItemBudgetUsd = workItemBudgetUsd;
        this.runBudgetUsd = runBudgetUsd;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public BigDecimal workItemBudgetUsd() {
        return workItemBudgetUsd;
    }

    public BigDecimal runBudgetUsd() {
        return runBudgetUsd;
    }
}
