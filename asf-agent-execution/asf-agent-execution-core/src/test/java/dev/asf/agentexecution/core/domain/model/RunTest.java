package dev.asf.agentexecution.core.domain.model;

import dev.asf.agentexecution.core.domain.event.AttemptEndedEvent;
import dev.asf.agentexecution.core.domain.event.DefectsFoundEvent;
import dev.asf.agentexecution.core.domain.event.RunCompletedEvent;
import dev.asf.agentexecution.core.domain.event.RunFailedEvent;
import dev.asf.agentexecution.core.domain.event.RunStartedEvent;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunTest {

    private static final int MAX_ATTEMPTS = 2;
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant LEASE = NOW.plusSeconds(60);
    private static final Instant EXPIRED = LEASE.plusSeconds(1);
    private static final Instant ENDED = NOW.plusSeconds(30);
    private static final RunTask TASK =
            new RunTask(new WorkItemId(new UUID(0, 2)), "implement", "coder", "demo", "Do it");

    private final Run run = Run.createNew(new RunId(new UUID(0, 1)), TASK, new AgentVersionNumber(1, 0, 0));

    @Test
    void keepsWhenItEndedInWhateverWayAndALateReportDoesNotMoveIt() {
        claim(NOW);
        assertNull(run.endedAt());
        assertTrue(run.finish(1, new RunOutcome.Succeeded("s", "o"), ENDED));
        assertFalse(run.finish(1, new RunOutcome.Succeeded("s", "o"), ENDED.plusSeconds(9)));
        assertFalse(run.cancel(ENDED.plusSeconds(9)));
        assertEquals(ENDED, run.endedAt());

        var cancelled = Run.createNew(new RunId(UUID.randomUUID()), TASK, new AgentVersionNumber(1, 0, 0));
        assertTrue(cancelled.cancel(ENDED));
        assertEquals(ENDED, cancelled.endedAt());

        var lost = Run.createNew(new RunId(UUID.randomUUID()), TASK, new AgentVersionNumber(1, 0, 0));
        lost.claim(NOW, LEASE, 1, "hash");
        lost.giveUp(EXPIRED, 1);
        assertEquals(EXPIRED, lost.endedAt());
    }

    @Test
    void aNewRunWaitsInTheQueueWithoutEvents() {
        assertEquals(RunStatus.QUEUED, run.status());
        assertEquals(0, run.attempt());
        assertFalse(run.hasEvents());
    }

    @Test
    void keepsTheRiskClaimOfARunThatSucceededOrFoundDefects() {
        var claim = new RiskClaim(new RiskTier(3), "It decides who may log in");
        for (var outcome : List.of(
                new RunOutcome.Succeeded("s", "o", claim), new RunOutcome.DefectsFound("s", "f", claim))) {
            var claimed = Run.createNew(new RunId(UUID.randomUUID()), TASK, new AgentVersionNumber(1, 0, 0));
            claimed.claim(NOW, LEASE, MAX_ATTEMPTS, "hash");

            assertTrue(claimed.finish(1, outcome, ENDED));

            assertEquals(outcome, claimed.result());
        }
    }

    @Test
    void aReportWithoutARiskClaimsNothingAsOneOfAnOlderWorkerOrAFailedRun() {
        assertNull(new RunOutcome.Succeeded("s", "o").risk());
        assertNull(new RunOutcome.DefectsFound("s", "f").risk());
        claim(NOW);

        assertTrue(run.finish(1, new RunOutcome.Failed("broken"), ENDED));

        assertEquals(new RunOutcome.Failed("broken"), run.result());
        assertThrows(IllegalArgumentException.class, () -> new RiskClaim(new RiskTier(1), " "));
    }

    @Test
    void aClaimStartsAnAttempt() {
        claim(NOW);

        assertEquals(RunStatus.RUNNING, run.status());
        assertTrue(run.isHeldBy(1));
        assertTrue(run.isActive(LEASE));
        assertFalse(run.isActive(EXPIRED));
        var event = assertInstanceOf(RunStartedEvent.class, run.getEvents().getFirst());
        assertEquals(run.id(), event.runId());
        assertEquals(TASK.workItemId(), event.workItemId());
        assertEquals("implement", event.stage());
        assertEquals(1, event.attempt());
    }

    @Test
    void aRunWithAValidLeaseCannotBeClaimed() {
        claim(NOW);

        assertThrows(IllegalStateException.class, () -> claim(LEASE));
    }

    @Test
    void aNewClaimReplacesAnExpiredOne() {
        claim(NOW);
        run.openWorkspace(1);

        run.claim(EXPIRED, EXPIRED.plusSeconds(60), MAX_ATTEMPTS, "second");

        assertEquals("second", run.tokenHash());
        assertFalse(run.workspaceOpened());
        var recorded = run.getEvents().size();
        assertFalse(run.renew(1, EXPIRED));
        assertFalse(run.openWorkspace(1));
        assertFalse(run.finish(1, new RunOutcome.Succeeded("late", "stale"), ENDED));
        assertEquals(RunStatus.RUNNING, run.status());
        assertEquals(recorded, run.getEvents().size());
        assertTrue(run.renew(2, EXPIRED.plusSeconds(90)));
        assertEquals(EXPIRED.plusSeconds(90), run.leaseUntil());
    }

    @Test
    void givesUpOnlyAfterTheLastAttemptExpired() {
        claim(NOW);
        assertThrows(IllegalStateException.class, () -> run.giveUp(EXPIRED, MAX_ATTEMPTS));
        run.claim(EXPIRED, EXPIRED.plusSeconds(60), MAX_ATTEMPTS, "second");
        assertThrows(IllegalStateException.class, () -> run.giveUp(EXPIRED, MAX_ATTEMPTS));
        var later = EXPIRED.plusSeconds(61);
        assertThrows(IllegalStateException.class, () -> claim(later));

        run.giveUp(later, MAX_ATTEMPTS);

        assertEquals(RunStatus.FAILED, run.status());
        var event = assertInstanceOf(RunFailedEvent.class, run.getEvents().getLast());
        assertEquals("The agent worker stopped responding on all 2 attempts", event.reason());
    }

    @Test
    void successEndsTheClaim() {
        claim(NOW);

        assertTrue(run.finish(1, new RunOutcome.Succeeded("s", "o"), ENDED));

        assertEquals(RunStatus.SUCCEEDED, run.status());
        assertNull(run.leaseUntil());
        assertFalse(run.isActive(NOW));
        assertInstanceOf(RunCompletedEvent.class, run.getEvents().getLast());
        assertFalse(run.finish(1, new RunOutcome.Failed("again"), ENDED));
        assertEquals(3, run.getEvents().size());
    }

    @Test
    void aReportedFailureEndsTheRunAtOnce() {
        claim(NOW);

        run.finish(1, new RunOutcome.Failed("Which service?"), ENDED);

        assertEquals(RunStatus.FAILED, run.status());
        var event = assertInstanceOf(RunFailedEvent.class, run.getEvents().getLast());
        assertEquals("Which service?", event.reason());
    }

    @Test
    void defectsEndTheRunAndKeepTheFindings() {
        claim(NOW);
        var outcome = new RunOutcome.DefectsFound("Wrong", "findings");

        assertTrue(run.finish(1, outcome, ENDED));

        assertEquals(RunStatus.DEFECTS_FOUND, run.status());
        assertEquals(outcome, run.result());
        assertNull(run.leaseUntil());
        var event = assertInstanceOf(DefectsFoundEvent.class, run.getEvents().getLast());
        assertEquals(run.id(), event.runId());
        assertEquals("implement", event.stage());
        assertEquals("findings", event.findings());
        assertEquals(3, run.getEvents().size());

        assertFalse(run.finish(1, new RunOutcome.Succeeded("late", "stale"), ENDED));
        assertFalse(run.cancel(ENDED));
        assertEquals(outcome, run.result());
        assertEquals(3, run.getEvents().size());
    }

    @Test
    void cancellingEndsAQueuedRunWithoutAnEvent() {
        assertTrue(run.cancel(ENDED));

        assertEquals(RunStatus.CANCELLED, run.status());
        assertFalse(run.hasEvents());
        assertThrows(IllegalStateException.class, () -> claim(NOW));
    }

    @Test
    void cancellingStopsARunningRunAndItsLateResultIsIgnored() {
        claim(NOW);

        assertTrue(run.cancel(ENDED));

        assertEquals(RunStatus.CANCELLED, run.status());
        assertNull(run.leaseUntil());
        assertFalse(run.isActive(NOW));
        assertFalse(run.renew(1, LEASE));
        assertFalse(run.openWorkspace(1));
        assertFalse(run.finish(1, new RunOutcome.Succeeded("late", "stale"), ENDED));
        assertNull(run.result());
        assertEquals(List.of(1), endedAttempts());
    }

    @Test
    void aFirstClaimAndTheCancellingOfAQueuedRunEndNoAttempt() {
        claim(NOW);
        assertEquals(List.of(), endedAttempts());

        var queued = Run.createNew(new RunId(new UUID(0, 5)), TASK, new AgentVersionNumber(1, 0, 0));
        queued.cancel(ENDED);
        assertFalse(queued.hasEvents());
    }

    @Test
    void aClaimThatReplacesAnAttemptEndsIt() {
        claim(NOW);
        run.claim(EXPIRED, EXPIRED.plusSeconds(60), 3, "second");

        assertEquals(List.of(1), endedAttempts());
        assertInstanceOf(RunStartedEvent.class, run.getEvents().getLast());
    }

    @Test
    void endingTheRunEndsTheAttemptAlsoWhenItFailsOrFindsDefects() {
        claim(NOW);
        run.claim(EXPIRED, EXPIRED.plusSeconds(60), 3, "second");
        run.finish(2, new RunOutcome.Failed("broken"), ENDED);

        assertEquals(List.of(1, 2), endedAttempts());
    }

    @Test
    void givingUpEndsTheLastAttempt() {
        claim(NOW);
        run.claim(EXPIRED, EXPIRED.plusSeconds(60), MAX_ATTEMPTS, "second");
        run.giveUp(EXPIRED.plusSeconds(61), MAX_ATTEMPTS);

        assertEquals(List.of(1, 2), endedAttempts());
    }

    private List<Integer> endedAttempts() {
        return run.getEvents().stream()
                .filter(AttemptEndedEvent.class::isInstance)
                .map(e -> ((AttemptEndedEvent) e).attempt())
                .toList();
    }

    @Test
    void anEndedRunCannotBeCancelled() {
        claim(NOW);
        run.finish(1, new RunOutcome.Succeeded("s", "o"), ENDED);

        assertFalse(run.cancel(ENDED));

        assertEquals(RunStatus.SUCCEEDED, run.status());
    }

    private void claim(Instant now) {
        run.claim(now, now.plusSeconds(60), MAX_ATTEMPTS, "first");
    }
}
