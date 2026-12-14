package dev.asf.governance.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.asf.governance.core.domain.event.BudgetExceededEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BudgetTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 1));
    private static final RunId RUN = new RunId(new UUID(0, 2));
    private static final RunId OTHER_RUN = new RunId(new UUID(0, 3));

    private final Budget budget = Budget.createNew(WORK_ITEM, amounts("40", "6"));

    @Test
    void costBelowTheBudgetsIsNotAnnounced() {
        budget.check(RUN, usd("5.999999"), usd("39.999999"));

        assertEquals(List.of(), events(budget));
    }

    @Test
    void costEqualToTheBudgetOfARunUsesItUp() {
        budget.check(RUN, usd("6.00"), usd("20"));

        var event = events(budget).getFirst();
        assertEquals(WORK_ITEM, event.workItemId());
        assertEquals(RUN, event.runId());
        assertEquals(BudgetScope.RUN, event.scope());
        assertEquals(usd("6"), event.budgetUsd());
        assertEquals(usd("6.00"), event.costUsd());
    }

    @Test
    void costEqualToTheBudgetOfTheWorkItemUsesItUp() {
        budget.check(RUN, usd("1"), usd("40"));

        var event = events(budget).getFirst();
        assertEquals(BudgetScope.WORK_ITEM, event.scope());
        assertEquals(usd("40"), event.budgetUsd());
        assertEquals(usd("40"), event.costUsd());
    }

    @Test
    void namesTheWorkItemIfBothAreUsedUp() {
        budget.check(RUN, usd("7"), usd("41"));

        assertEquals(
                List.of(BudgetScope.WORK_ITEM),
                events(budget).stream().map(BudgetExceededEvent::scope).toList());
    }

    @Test
    void announcesEachRunOnce() {
        budget.check(RUN, usd("7"), usd("7"));
        budget.check(RUN, usd("8"), usd("8"));
        budget.check(OTHER_RUN, usd("7"), usd("15"));

        assertEquals(
                List.of(RUN, OTHER_RUN),
                events(budget).stream().map(BudgetExceededEvent::runId).toList());
    }

    @Test
    void aStoredBudgetRemembersTheRunsItAnnounced() {
        budget.check(RUN, usd("7"), usd("7"));
        var loaded = Budget.createExisting(WORK_ITEM, budget.amounts(), budget.exceededRuns());

        loaded.check(RUN, usd("7"), usd("7"));

        assertEquals(List.of(), events(loaded));
    }

    @Test
    void amountsMustBeAboveZero() {
        for (var amount : new String[] {null, "0", "-1"}) {
            assertThrows(IllegalArgumentException.class, () -> amounts(amount, "6"));
            assertThrows(IllegalArgumentException.class, () -> amounts("40", amount));
        }
    }

    private static List<BudgetExceededEvent> events(Budget budget) {
        return budget.getEvents().stream().map(BudgetExceededEvent.class::cast).toList();
    }

    private static BudgetAmounts amounts(String workItem, String run) {
        return new BudgetAmounts(
                workItem == null ? null : usd(workItem), run == null ? null : usd(run));
    }

    private static BigDecimal usd(String amount) {
        return new BigDecimal(amount);
    }
}
