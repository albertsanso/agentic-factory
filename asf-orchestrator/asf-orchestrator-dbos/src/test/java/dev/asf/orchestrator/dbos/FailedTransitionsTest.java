package dev.asf.orchestrator.dbos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.dbos.transact.DBOS;
import dev.dbos.transact.workflow.ErrorResult;
import dev.dbos.transact.workflow.ForkOptions;
import dev.dbos.transact.workflow.StepInfo;
import dev.dbos.transact.workflow.WorkflowState;
import dev.dbos.transact.workflow.WorkflowStatus;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FailedTransitionsTest {

    private final DBOS dbos = mock(DBOS.class);
    private final FailedTransitions transitions = new FailedTransitions(dbos, "2");

    private void workflow(WorkflowState state, String version, StepInfo... steps) {
        var status = mock(WorkflowStatus.class);
        when(status.workflowId()).thenReturn("event");
        when(status.status()).thenReturn(state);
        when(status.appVersion()).thenReturn(version);
        when(dbos.getWorkflowStatus("event")).thenReturn(Optional.of(status));
        when(dbos.listWorkflowSteps("event")).thenReturn(List.of(steps));
    }

    private static StepInfo step(int number, boolean failed) {
        var step = mock(StepInfo.class);
        when(step.functionId()).thenReturn(number);
        when(step.error()).thenReturn(failed ? mock(ErrorResult.class) : null);
        return step;
    }

    private int retriedFrom() {
        assertEquals(FailedTransitions.Retry.STARTED, transitions.retry("event", "ann"));
        var from = org.mockito.ArgumentCaptor.forClass(Integer.class);
        verify(dbos).forkWorkflow(eq("event"), from.capture(), any(ForkOptions.class));
        return from.getValue();
    }

    @Test
    void keepsWhatTheStepsBeforeTheFailedOneDecided() {
        workflow(WorkflowState.ERROR, "2", step(0, false), step(1, true));

        assertEquals(1, retriedFrom());
    }

    @Test
    void startsOverIfNoStepFailed() {
        // As when the stored result of a step cannot be read.
        workflow(WorkflowState.ERROR, "2", step(0, false), step(1, false));

        assertEquals(0, retriedFrom());
    }

    @Test
    void startsOverWithTheStepsOfAnotherVersion() {
        workflow(WorkflowState.ERROR, "1", step(0, false), step(1, true));

        assertEquals(0, retriedFrom());
    }

    @Test
    void listsAndRetriesWhatWasGivenUp() {
        workflow(WorkflowState.CANCELLED, "2", step(0, false));
        var given = dbos.getWorkflowStatus("event").orElseThrow();
        when(given.attributes())
                .thenReturn(Map.of(AbandonedTransitions.TAKEOVERS, 5, AbandonedTransitions.TAKEOVERS_OF, "event"));
        when(dbos.listWorkflows(argThat(input -> input.status().contains(WorkflowState.CANCELLED))))
                .thenReturn(List.of(given));

        assertEquals(
                List.of("Given up: it was taken over 5 times and never ended"),
                transitions.list().stream()
                        .map(FailedTransitions.FailedTransition::error)
                        .toList());
        assertEquals(0, retriedFrom());
    }

    @Test
    void retriesOnlyWhatFailed() {
        workflow(WorkflowState.SUCCESS, "2");

        assertEquals(FailedTransitions.Retry.NOT_FAILED, transitions.retry("event", "ann"));
        assertEquals(FailedTransitions.Retry.UNKNOWN, transitions.retry("other", "ann"));
        verify(dbos, never()).forkWorkflow(any(), anyInt(), any(ForkOptions.class));
    }
}
