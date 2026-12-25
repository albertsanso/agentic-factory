package dev.asf.governance.core.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.governance.core.BudgetRejection;
import dev.asf.governance.core.BudgetView;
import dev.asf.governance.core.ProjectBudgets;
import dev.asf.governance.core.application.findbudget.FindBudgetQuery;
import dev.asf.governance.core.application.findbudget.FindBudgetQueryHandler;
import dev.asf.governance.core.application.setbudget.SetBudgetCommand;
import dev.asf.governance.core.application.setbudget.SetBudgetCommandHandler;
import dev.asf.governance.core.domain.model.BudgetAmounts;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

/** Setting and finding the budget of a work item. */
class BudgetOfAWorkItemTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 1));
    private static final WorkItemId UNKNOWN = new WorkItemId(new UUID(0, 2));
    private static final BudgetAmounts DEFAULTS = new BudgetAmounts(new BigDecimal("40"), new BigDecimal("6"));

    private final InMemoryBudgets budgets = new InMemoryBudgets();
    private final FakeProjects projects = new FakeProjects();
    private String project = "default";
    private BigDecimal cost = BigDecimal.ZERO;

    private final RunCosts costs = new RunCosts() {
            @Override
            public java.util.Map<WorkItemId, Cost> ofWorkItems(java.util.Collection<WorkItemId> ids) {
                throw new UnsupportedOperationException();
            }


        @Override
        public Optional<RunCost> ofRun(RunId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Cost ofWorkItem(WorkItemId id) {
            return new Cost(cost, false);
        }
    };

    private final WorkItemApi workItems = new WorkItemApi() {

        @Override
        public Optional<WorkItemView> find(WorkItemId id) {
            return id.equals(WORK_ITEM)
                    ? Optional.of(new WorkItemView(
                            id, "demo", project, "Do it", WorkItemStatus.RECEIVED, null, null, List.of(), 0,
                            new WorkflowRef("simple", "1.0.0"), "requester", false))
                    : Optional.empty();
        }

        @Override
        public boolean enterStage(WorkItemId id, String stage, RunId runId, RunId after) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean rework(WorkItemId id, String stage, RunId runId, RunId after) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean awaitApproval(WorkItemId id, RunId runId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean awaitDelivery(WorkItemId id, RunId runId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean requestChanges(WorkItemId id, String stage, RunId runId, RunId after, String comment) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void complete(WorkItemId id, RunId runId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void block(WorkItemId id, RunId runId, String reason, List<String> roundsUsedBy) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean inReview(WorkItemId id, RunId runId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean revise(
                WorkItemId id,
                String stage,
                RunId runId,
                RunId after,
                WorkItemView.Clarification.Kind kind,
                String text,
                boolean countsAsRound) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void blockInReview(
                WorkItemId id,
                RunId after,
                String stage,
                String reason,
                WorkItemView.Clarification.Kind kind,
                String text,
                List<String> roundsUsedBy) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void merged(WorkItemId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void closed(WorkItemId id, String reason) {
            throw new UnsupportedOperationException();
        }
    };

    @Test
    void showsTheDefaultsBeforeTheFirstCheck() {
        assertEquals(view("40", "6", "0", "40"), find(WORK_ITEM));
        assertTrue(budgets.find(WORK_ITEM).isEmpty());
    }

    @Test
    void showsTheBudgetsOfTheProjectAndTheDefaultsWhereItSetsNone() {
        project = "shop";
        projects.add("shop", "low", new BigDecimal("15"), new BigDecimal("2"), Map.of());
        assertEquals(view("15", "2", "0", "15"), find(WORK_ITEM));

        projects.add("shop", "low", null, new BigDecimal("2"), Map.of());
        assertEquals(view("40", "2", "0", "40"), find(WORK_ITEM));

        projects.add("shop", "low", null, null, Map.of());
        assertEquals(view("40", "6", "0", "40"), find(WORK_ITEM));
    }

    @Test
    void rejectsAnAmountThatIsMissingZeroOrNegative() {
        for (var amount : new BigDecimal[] {null, BigDecimal.ZERO, BigDecimal.ONE.negate()}) {
            for (var response : List.of(set(WORK_ITEM, amount, BigDecimal.ONE), set(WORK_ITEM, BigDecimal.ONE, amount))) {
                assertFalse(response.isSuccess());
                assertInstanceOf(BudgetRejection.InvalidAmount.class, response.getResponse());
            }
        }
        assertTrue(budgets.find(WORK_ITEM).isEmpty());
    }

    @Test
    void acceptsABudgetBelowTheCostAndShowsThatNothingIsLeft() {
        cost = new BigDecimal("5");

        assertTrue(set(WORK_ITEM, new BigDecimal("4"), new BigDecimal("1")).isSuccess());

        assertEquals(view("4", "1", "5", "0"), find(WORK_ITEM));
    }

    @Test
    void changesAStoredBudget() {
        set(WORK_ITEM, new BigDecimal("4"), new BigDecimal("1"));
        set(WORK_ITEM, new BigDecimal("8"), new BigDecimal("2"));

        assertEquals(view("8", "2", "0", "8"), find(WORK_ITEM));
    }

    @Test
    void everyChangeRecordsBothAmountsAndWhoSetThem_alsoTheFirstOne() {
        set(WORK_ITEM, new BigDecimal("4"), new BigDecimal("1"));
        set(WORK_ITEM, new BigDecimal("8"), new BigDecimal("2"));

        var changes = budgets.published.stream()
                .map(dev.asf.governance.core.domain.event.BudgetChangedEvent.class::cast)
                .toList();
        assertEquals(2, changes.size());
        assertEquals(new BigDecimal("4"), changes.getFirst().workItemUsd());
        assertEquals(new BigDecimal("1"), changes.getFirst().runUsd());
        assertEquals("ops", changes.getFirst().actor());
        assertEquals(new BigDecimal("8"), changes.getLast().workItemUsd());
    }

    @Test
    void anInvalidOrUnknownChangeRecordsNothing() {
        set(UNKNOWN, BigDecimal.ONE, BigDecimal.ONE);
        set(WORK_ITEM, BigDecimal.ZERO, BigDecimal.ONE);

        assertTrue(budgets.published.isEmpty());
    }

    @Test
    void reportsAnUnknownWorkItem() {
        var response = set(UNKNOWN, BigDecimal.ONE, BigDecimal.ONE);

        assertInstanceOf(BudgetRejection.UnknownWorkItem.class, response.getResponse());
        assertFalse(findHandler().handle(new FindBudgetQuery(UNKNOWN)).isSuccess());
        assertTrue(budgets.find(UNKNOWN).isEmpty());
    }

    private DomainCommandResponse set(WorkItemId id, BigDecimal workItemBudget, BigDecimal runBudget) {
        return new SetBudgetCommandHandler(budgets, workItems)
                .handle(new SetBudgetCommand(id, workItemBudget, runBudget, "ops"));
    }

    private BudgetView find(WorkItemId id) {
        return findHandler().handle(new FindBudgetQuery(id)).getResponse();
    }

    private FindBudgetQueryHandler findHandler() {
        return new FindBudgetQueryHandler(
                budgets, costs, workItems, new ProjectBudgets(workItems, projects, DEFAULTS));
    }

    private static BudgetView view(String workItemBudget, String runBudget, String cost, String left) {
        return new BudgetView(
                new BigDecimal(workItemBudget),
                new BigDecimal(runBudget),
                new BigDecimal(cost),
                false,
                new BigDecimal(left));
    }
}
