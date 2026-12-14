package dev.asf.orchestrator.dbos;

import dev.asf.agentexecution.api.RunApi;
import dev.asf.orchestrator.core.application.chooseaction.ChooseActionQueryHandler;
import dev.asf.orchestrator.core.application.composeinstructions.ComposeInstructionsQueryHandler;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import dev.dbos.transact.DBOS;
import dev.dbos.transact.execution.ThrowingRunnable;
import dev.dbos.transact.execution.ThrowingSupplier;
import dev.dbos.transact.workflow.StepOptions;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.query.SynchronousQueryBus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatcher;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DeliveryWorkflowTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));
    private static final UUID EVENT = new UUID(0, 2);
    private static final RunId RUN = new RunId(EVENT);
    private static final RunId TESTED = new RunId(new UUID(0, 3));

    private static final CompiledWorkflow SIMPLE = new CompiledWorkflow(
            "simple",
            "1.0.0",
            List.of(new Stage("implement", "coder"), new Stage("test", "tester", new Rework("implement", 3))));

    private final DBOS dbos = mock(DBOS.class);
    private final WorkItemApi workItems = mock(WorkItemApi.class);
    private final RunApi runs = mock(RunApi.class);
    private final Workflows workflows = mock(Workflows.class);
    private final DeliveryWorkflow delivery = new DeliveryWorkflow(
            dbos,
            new SynchronousQueryBus(
                    List.of(new ChooseActionQueryHandler(), new ComposeInstructionsQueryHandler())),
            workItems,
            runs,
            workflows);

    @BeforeEach
    void workflowOfTheWorkItem() {
        when(workflows.find(SIMPLE.ref())).thenReturn(Optional.of(SIMPLE));
    }

    /** Runs each step at once. */
    @BeforeEach
    void steps() throws Exception {
        when(dbos.runStep(any(ThrowingSupplier.class), any(StepOptions.class)))
                .thenAnswer(call -> call.<ThrowingSupplier<?, ?>>getArgument(0).execute());
        doAnswer(call -> {
                    call.<ThrowingRunnable<?>>getArgument(0).execute();
                    return null;
                })
                .when(dbos)
                .runStep(any(ThrowingRunnable.class), any(StepOptions.class));
    }

    @Test
    void cancelsTheRunWhenTheWorkItemWasCancelledAfterEnteringTheStage() {
        when(workItems.enterStage(ID, "implement", RUN, null)).thenReturn(true);
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        var cancelled = view(WorkItemStatus.CANCELLED);
        when(workItems.find(ID)).thenReturn(inProgress, inProgress, cancelled);

        delivery.started(EVENT.toString(), ID.toString());

        verify(runs).request(eq(RUN), any());
        verify(runs).cancel(ID);
    }

    @Test
    void leavesTheRunOfAnOpenWorkItem() {
        when(workItems.enterStage(ID, "implement", RUN, null)).thenReturn(true);
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);

        delivery.started(EVENT.toString(), ID.toString());

        verify(runs).request(eq(RUN), any());
        verify(runs, never()).cancel(any());
    }

    @Test
    void requestsNoRunWhenTheStageIsHeldBack() {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);
        when(workItems.enterStage(ID, "implement", RUN, null)).thenReturn(false);

        delivery.started(EVENT.toString(), ID.toString());

        verifyNoInteractions(runs);
    }

    @Test
    void readsTheRoundCountInAStepBeforeItDecidesOnRework() throws Exception {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);
        when(workItems.rework(ID, "implement", RUN, TESTED)).thenReturn(true);

        defectsFound();

        var order = inOrder(dbos, workItems, runs);
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("countReworkRounds")));
        order.verify(workItems).find(ID);
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("rework")));
        order.verify(workItems).rework(ID, "implement", RUN, TESTED);
        order.verify(runs).request(eq(RUN), any());
    }

    @Test
    void blocksWhenTheCountReadHasReachedTheLimit() {
        var used = view(WorkItemStatus.IN_PROGRESS, 3);
        when(workItems.find(ID)).thenReturn(used);

        defectsFound();

        verify(workItems).block(eq(ID), eq(TESTED), contains("after 3 rework rounds"));
        verifyNoInteractions(runs);
    }

    @Test
    void requestsNoRunWhenTheReworkIsNotAllowed() {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);
        when(workItems.rework(ID, "implement", RUN, TESTED)).thenReturn(false);

        defectsFound();

        verifyNoInteractions(runs);
    }

    @Test
    void cancelsTheReworkRunWhenTheWorkItemWasCancelledInBetween() {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        var cancelled = view(WorkItemStatus.CANCELLED);
        // Read for the count, the workflow and the request, then again after it.
        when(workItems.find(ID)).thenReturn(inProgress, inProgress, inProgress, cancelled);
        when(workItems.rework(ID, "implement", RUN, TESTED)).thenReturn(true);

        defectsFound();

        verify(runs).request(eq(RUN), any());
        verify(runs).cancel(ID);
    }

    @Test
    void followsTheWorkflowOfTheWorkItemAndNotTheCurrentOne() {
        var older = new CompiledWorkflow("simple", "0.9.0", List.of(new Stage("design", "coder")));
        var item = view(WorkItemStatus.IN_PROGRESS, 0, older.ref());
        when(workItems.find(ID)).thenReturn(item);
        when(workflows.find(older.ref())).thenReturn(Optional.of(older));
        when(workflows.current()).thenReturn(SIMPLE);

        delivery.started(EVENT.toString(), ID.toString());

        verify(workItems).enterStage(ID, "design", RUN, null);
        verify(workflows, never()).current();
    }

    @Test
    void readsTheWorkflowInAStepBeforeItDecides() throws Exception {
        var inProgress = view(WorkItemStatus.IN_PROGRESS);
        when(workItems.find(ID)).thenReturn(inProgress);

        delivery.started(EVENT.toString(), ID.toString());

        var order = inOrder(dbos, workflows, workItems);
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("findWorkflow")));
        order.verify(workflows).find(SIMPLE.ref());
        order.verify(dbos).runStep(any(ThrowingSupplier.class), argThat(named("enterStage")));
        order.verify(workItems).enterStage(ID, "implement", RUN, null);
    }

    private void defectsFound() {
        delivery.defectsFound(EVENT.toString(), ID.toString(), "test", "off by one", TESTED.value().toString());
    }

    private static ArgumentMatcher<StepOptions> named(String name) {
        return options -> options != null && options.name().equals(name);
    }

    private static Optional<WorkItemView> view(WorkItemStatus status) {
        return view(status, 0);
    }

    private static Optional<WorkItemView> view(WorkItemStatus status, int reworkRounds) {
        return view(status, reworkRounds, SIMPLE.ref());
    }

    private static Optional<WorkItemView> view(WorkItemStatus status, int reworkRounds, WorkflowRef workflow) {
        return Optional.of(new WorkItemView(
                ID, "demo", "Do it", status, "implement", null, List.of(), reworkRounds, workflow));
    }
}
