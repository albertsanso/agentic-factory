package dev.asf.orchestrator.dbos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.dbos.transact.DBOS;
import dev.dbos.transact.workflow.ListWorkflowsInput;
import dev.dbos.transact.workflow.WorkflowState;
import dev.dbos.transact.workflow.WorkflowStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AbandonedTransitionsTest {

    private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");
    private static final Duration LIMIT = Duration.ofMinutes(2);

    private final DBOS dbos = mock(DBOS.class);
    private final List<WorkflowStatus> pending = new ArrayList<>();
    private final AbandonedTransitions transitions =
            new AbandonedTransitions(dbos, "2", LIMIT, 5, Clock.fixed(NOW, ZoneOffset.UTC));

    /** Answers as DBOS does: by status, creation and, if it is asked for, version. */
    @BeforeEach
    void list() {
        when(dbos.listWorkflows(any())).thenAnswer(call -> {
            var input = call.<ListWorkflowsInput>getArgument(0);
            assertEquals(List.of(WorkflowState.PENDING), input.status());
            return pending.stream()
                    .filter(workflow -> !workflow.createdAt().isAfter(input.endTime()))
                    .filter(workflow -> input.applicationVersion() == null
                            || input.applicationVersion().contains(workflow.appVersion()))
                    .toList();
        });
    }

    private void workflow(String id, String version, Duration createdAgo, Duration startedAgo, Map<String, Object> attributes) {
        var status = mock(WorkflowStatus.class);
        when(status.workflowId()).thenReturn(id);
        when(status.appVersion()).thenReturn(version);
        when(status.createdAt()).thenReturn(NOW.minus(createdAgo));
        when(status.startedAt()).thenReturn(startedAgo == null ? null : NOW.minus(startedAgo));
        when(status.attributes()).thenReturn(attributes);
        pending.add(status);
    }

    private static Map<String, Object> taken(int times, String id) {
        return Map.of(AbandonedTransitions.TAKEOVERS, times, AbandonedTransitions.TAKEOVERS_OF, id);
    }

    private void untouched() {
        verify(dbos, never()).resumeWorkflows(any());
        verify(dbos, never()).updateWorkflowAttributes(any(), any());
        verify(dbos, never()).cancelWorkflow(any());
    }

    @Test
    void takesOverOneThatWasStartedDirectlyAndCountsItFirst() {
        workflow("event", "2", Duration.ofMinutes(3), null, null);

        transitions.takeOver();

        var order = inOrder(dbos);
        order.verify(dbos).updateWorkflowAttributes("event", taken(1, "event"));
        order.verify(dbos).resumeWorkflows(List.of("event"));
    }

    @Test
    void leavesAloneWhatIsYoungOrWasClaimedAgainAMomentAgo() {
        workflow("young", "2", Duration.ofSeconds(119), null, null);
        workflow("claimed", "2", Duration.ofMinutes(10), Duration.ofSeconds(5), taken(1, "claimed"));

        transitions.takeOver();

        untouched();
    }

    @Test
    void takesOverAgainOneWhoseLastTakeoverDidNotEnd() {
        workflow("event", "2", Duration.ofMinutes(10), Duration.ofMinutes(3), taken(4, "event"));

        transitions.takeOver();

        verify(dbos).updateWorkflowAttributes("event", taken(5, "event"));
        verify(dbos).resumeWorkflows(List.of("event"));
    }

    @Test
    void givesUpAfterTheLastTakeover() {
        workflow("event", "2", Duration.ofMinutes(20), Duration.ofMinutes(3), taken(5, "event"));

        transitions.takeOver();

        verify(dbos).cancelWorkflow("event");
        verify(dbos, never()).resumeWorkflows(any());
    }

    @Test
    void aRetryDoesNotInheritTheTakeoversOfTheWorkflowThatWasGivenUp() {
        workflow("event-retry", "2", Duration.ofMinutes(3), Duration.ofMinutes(3), taken(5, "event"));

        transitions.takeOver();

        verify(dbos).updateWorkflowAttributes("event-retry", taken(1, "event-retry"));
        verify(dbos).resumeWorkflows(List.of("event-retry"));
    }

    @Test
    void leavesAloneWhatAnotherVersionStarted() {
        workflow("old", "1", Duration.ofHours(1), null, null);

        transitions.takeOver();

        untouched();
    }

    @Test
    void refusesLimitsThatAreNotAboveZero() {
        var clock = Clock.systemUTC();
        assertThrows(
                IllegalArgumentException.class, () -> new AbandonedTransitions(dbos, "2", Duration.ZERO, 5, clock));
        assertThrows(IllegalArgumentException.class, () -> new AbandonedTransitions(dbos, "2", LIMIT, 0, clock));
    }
}
