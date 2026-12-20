package dev.asf.governance.core.domain.model;

import dev.asf.governance.core.domain.event.BudgetChangedEvent;
import dev.asf.governance.core.domain.event.BudgetExceededEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the budgets of one work item. It stores no cost; whoever checks it names what was spent. It
 * remembers the runs for which it announced that a budget is used up, to announce it once per run.
 */
public class Budget extends Entity {

    private final WorkItemId workItemId;
    private BudgetAmounts amounts;
    private final Set<RunId> exceededRuns;

    private Budget(WorkItemId workItemId, BudgetAmounts amounts, Set<RunId> exceededRuns) {
        this.workItemId = Objects.requireNonNull(workItemId, "workItemId must not be null");
        this.amounts = Objects.requireNonNull(amounts, "amounts must not be null");
        this.exceededRuns = new LinkedHashSet<>(exceededRuns);
    }

    public static Budget createNew(WorkItemId workItemId, BudgetAmounts amounts) {
        return new Budget(workItemId, amounts, Set.of());
    }

    /** A budget loaded from storage: no events. */
    public static Budget createExisting(WorkItemId workItemId, BudgetAmounts amounts, Set<RunId> exceededRuns) {
        return new Budget(workItemId, amounts, exceededRuns);
    }

    /** A person sets the amounts; it is recorded also when they are the same, as the person did act. */
    public void change(BudgetAmounts amounts, String actor) {
        this.amounts = Objects.requireNonNull(amounts, "amounts must not be null");
        publishEvent(BudgetChangedEvent.of(workItemId, amounts.workItemUsd(), amounts.runUsd(), actor));
    }

    /**
     * A budget is used up when the cost has reached it. If both are, the work item counts, because a retry alone
     * does not help then.
     */
    public void check(RunId runId, BigDecimal runCostUsd, BigDecimal workItemCostUsd) {
        if (workItemCostUsd.compareTo(amounts.workItemUsd()) >= 0) {
            exceeded(runId, BudgetScope.WORK_ITEM, amounts.workItemUsd(), workItemCostUsd);
        } else if (runCostUsd.compareTo(amounts.runUsd()) >= 0) {
            exceeded(runId, BudgetScope.RUN, amounts.runUsd(), runCostUsd);
        }
    }

    private void exceeded(RunId runId, BudgetScope scope, BigDecimal budgetUsd, BigDecimal costUsd) {
        if (exceededRuns.add(runId)) {
            publishEvent(BudgetExceededEvent.of(workItemId, runId, scope, budgetUsd, costUsd));
        }
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public BudgetAmounts amounts() {
        return amounts;
    }

    public Set<RunId> exceededRuns() {
        return Set.copyOf(exceededRuns);
    }
}
