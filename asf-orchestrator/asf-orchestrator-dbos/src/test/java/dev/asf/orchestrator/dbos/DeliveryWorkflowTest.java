package dev.asf.orchestrator.dbos;

import dev.asf.agentexecution.api.RunApi;
import dev.asf.orchestrator.core.WorkflowInterpreter;
import dev.asf.orchestrator.core.application.chooseaction.ChooseActionQueryHandler;
import dev.asf.orchestrator.core.application.composeinstructions.ComposeInstructionsQueryHandler;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DeliveryWorkflowTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));
    private static final UUID EVENT = new UUID(0, 2);
    private static final RunId RUN = new RunId(EVENT);

    private final DBOS dbos = mock(DBOS.class);
    private final WorkItemApi workItems = mock(WorkItemApi.class);
    private final RunApi runs = mock(RunApi.class);
    private final DeliveryWorkflow delivery = new DeliveryWorkflow(
            dbos,
            new SynchronousQueryBus(List.of(
                    new ChooseActionQueryHandler(new WorkflowInterpreter(
                            new CompiledWorkflow("simple", "1.0.0", List.of(new Stage("implement", "coder"))))),
                    new ComposeInstructionsQueryHandler())),
            workItems,
            runs);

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
        when(workItems.find(ID)).thenReturn(inProgress, cancelled);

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
        when(workItems.enterStage(ID, "implement", RUN, null)).thenReturn(false);

        delivery.started(EVENT.toString(), ID.toString());

        verifyNoInteractions(runs);
    }

    private static Optional<WorkItemView> view(WorkItemStatus status) {
        return Optional.of(new WorkItemView(ID, "demo", "Do it", status, "implement", null, List.of()));
    }
}
