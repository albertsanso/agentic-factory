package dev.asf.agentexecution.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReplayRunTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final RunId id = new RunId(UUID.randomUUID());
    private final RunId repeated = new RunId(UUID.randomUUID());

    private Run replay() {
        return Run.createReplay(
                id,
                new RunTask(
                        new WorkItemId(id.value()), "implement", "coder", "demo", "Do it", null,
                        new RunStart("abc", null, null, null)),
                AgentVersionNumber.parse("1.0.0"),
                repeated,
                "ops");
    }

    private static List<String> events(Run run) {
        return run.getEvents().stream().map(event -> event.getClass().getSimpleName()).toList();
    }

    @Test
    void endsWithAnEventOfItsOwnAndNoneOfTheEventsThatStartWorkflowsWhateverTheOutcome() {
        for (var outcome : List.of(
                new RunOutcome.Succeeded("s", "o"),
                new RunOutcome.DefectsFound("s", "findings"),
                new RunOutcome.Failed("broke", FailureCause.AGENT))) {
            var run = replay();
            run.claim(NOW, NOW.plusSeconds(60), 1, "token");

            assertTrue(run.finish(1, outcome, NOW));

            assertEquals(
                    List.of("ReplayRequestedEvent", "RunStartedEvent", "AttemptEndedEvent", "ReplayEndedEvent"),
                    events(run));
        }
    }

    @Test
    void givenUpItEndsTheSameWay() {
        var run = replay();
        run.claim(NOW, NOW.plusSeconds(60), 1, "token");

        run.giveUp(NOW.plusSeconds(61), 1);

        assertEquals("ReplayEndedEvent", events(run).getLast());
    }

    @Test
    void canBeStoppedOnceByAPersonWhichIsRecorded() {
        var run = replay();

        assertTrue(run.stop("ops", NOW));
        assertFalse(run.stop("ops", NOW));

        assertEquals(RunStatus.CANCELLED, run.status());
        assertEquals(List.of("ReplayRequestedEvent", "ReplayStoppedEvent"), events(run));
    }

    @Test
    void onlyAReplayCanBeStopped() {
        var run = Run.createNew(
                id, new RunTask(new WorkItemId(UUID.randomUUID()), "implement", "coder", "demo", "x"),
                AgentVersionNumber.parse("1.0.0"));

        assertFalse(run.stop("ops", NOW));

        assertEquals(RunStatus.QUEUED, run.status());
    }
}
