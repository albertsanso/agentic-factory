package dev.asf.governance.core.application.checkbudget;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.governance.core.BudgetStatus;
import dev.asf.governance.core.application.InMemoryBudgets;
import dev.asf.governance.core.domain.model.Budget;
import dev.asf.governance.core.domain.model.BudgetAmounts;
import dev.asf.governance.core.domain.model.BudgetScope;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CheckBudgetCommandHandlerTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 1));
    private static final RunId RUN = new RunId(new UUID(0, 2));
    private static final RunId UNKNOWN = new RunId(new UUID(0, 3));

    private final InMemoryBudgets budgets = new InMemoryBudgets();
    private BigDecimal runCost = BigDecimal.ZERO;
    private BigDecimal workItemCost = BigDecimal.ZERO;

    private final RunCosts costs = new RunCosts() {
            @Override
            public java.util.Map<WorkItemId, Cost> ofWorkItems(java.util.Collection<WorkItemId> ids) {
                throw new UnsupportedOperationException();
            }


        @Override
        public Optional<RunCost> ofRun(RunId id) {
            return id.equals(RUN)
                    ? Optional.of(new RunCost(WORK_ITEM, new Cost(runCost, true), new Cost(workItemCost, true)))
                    : Optional.empty();
        }

        @Override
        public Cost ofWorkItem(WorkItemId id) {
            throw new UnsupportedOperationException();
        }
    };

    @Test
    void storesTheDefaultsAtTheFirstCheckAndKeepsThemWhenTheyChange() {
        runCost = new BigDecimal("1.5");
        workItemCost = new BigDecimal("2.5");

        assertEquals(status("6", "1.5", "40", "2.5"), check("40", "6"));
        assertEquals(status("6", "1.5", "40", "2.5"), check("50", "8"));
        assertEquals(amounts("40", "6"), budgets.find(WORK_ITEM).orElseThrow().amounts());
    }

    @Test
    void keepsAnOwnBudget() {
        budgets.insertIfAbsent(Budget.createNew(WORK_ITEM, amounts("9", "3")));

        assertEquals(status("3", "0", "9", "0"), check("40", "6"));
    }

    @Test
    void recordsOnceForARunThatABudgetIsUsedUp() {
        runCost = new BigDecimal("6");
        workItemCost = new BigDecimal("6");

        check("40", "6");
        check("40", "6");

        assertEquals(1, budgets.published.size());
        assertEquals(
                BudgetScope.RUN,
                ((dev.asf.governance.core.domain.event.BudgetExceededEvent) budgets.published.getFirst()).scope());
    }

    @Test
    void refusesAnUnknownRun() {
        var response = handler("40", "6").handle(new CheckBudgetCommand(UNKNOWN));

        assertFalse(response.isSuccess());
        assertTrue(budgets.find(WORK_ITEM).isEmpty());
    }

    private BudgetStatus check(String workItemDefault, String runDefault) {
        var response = handler(workItemDefault, runDefault).handle(new CheckBudgetCommand(RUN));
        assertTrue(response.isSuccess());
        return (BudgetStatus) response.getResponse();
    }

    private CheckBudgetCommandHandler handler(String workItemDefault, String runDefault) {
        return new CheckBudgetCommandHandler(budgets, costs, amounts(workItemDefault, runDefault));
    }

    private static BudgetAmounts amounts(String workItem, String run) {
        return new BudgetAmounts(new BigDecimal(workItem), new BigDecimal(run));
    }

    private static BudgetStatus status(String runBudget, String runCost, String workItemBudget, String workItemCost) {
        return new BudgetStatus(
                new BigDecimal(runBudget),
                new BigDecimal(runCost),
                new BigDecimal(workItemBudget),
                new BigDecimal(workItemCost));
    }
}
