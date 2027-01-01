package dev.asf.agentexecution.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.model.RoleWork;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkOutcomes.Acceptance;
import dev.asf.workmanagement.api.WorkOutcomes.State;
import dev.asf.workmanagement.api.WorkOutcomes.WorkOutcome;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CanaryComparisonTest {

    private static final Instant START = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant NOW = START.plus(Duration.ofDays(5));
    private static final AgentVersionNumber IN_USE = new AgentVersionNumber(1, 0, 0);

    /** Compared from two work items on. */
    private final AgentCanary canary = AgentCanary.start(
            "coder", new AgentVersionNumber(1, 1, 0), List.of("demo"), new CanaryRules(2, 40, 30), BigDecimal.TEN,
            "ann", "why", false, START);

    private final List<RoleWork> work = new ArrayList<>();
    private final List<RoleWork> before = new ArrayList<>();
    private final Map<WorkItemId, WorkOutcome> outcomes = new HashMap<>();

    @Test
    void belowTheMinimumOnEitherSideThereAreTooFewAndTheFiguresAreStillThere() {
        add(work, State.DONE, Acceptance.ACCEPTED, 1, "2", 60);
        add(before, State.DONE, Acceptance.ACCEPTED, 0, "1", 30);
        add(before, State.DONE, Acceptance.ACCEPTED, 0, "1", 30);
        assertTrue(compare().tooFew());
        assertEquals(new BigDecimal("2.000000"), compare().canary().cost().averageUsd());
        assertEquals(new BigDecimal("1.000000"), compare().difference().costUsd());

        add(work, State.DONE, Acceptance.ACCEPTED, 0, "2", 60);
        assertFalse(compare().tooFew());

        before.removeLast();
        assertTrue(compare().tooFew());
    }

    @Test
    void comparesEachFigurePerWorkItem() {
        add(work, State.DONE, Acceptance.ACCEPTED, 1, "3", 100);
        add(work, State.CLOSED, Acceptance.CHANGED, 2, "1", 200);
        add(work, State.DONE, Acceptance.UNKNOWN, 0, "2", 300);
        // Such as a repository without pull requests: it counts, but nobody accepted or refused it.
        add(work, State.DONE, Acceptance.NOT_DECIDED, 0, "2", 400);
        add(before, State.DONE, Acceptance.ACCEPTED, 0, "4", 100);
        add(before, State.DONE, Acceptance.ACCEPTED, 1, "4", 100);

        var comparison = compare();

        assertEquals(4, comparison.canary().workItems());
        assertEquals(
                new CanaryComparison.Accepted(2, 1, 1, 0, new BigDecimal("0.5000")), comparison.canary().accepted());
        assertEquals(new BigDecimal("0.75"), comparison.canary().reworkRounds());
        assertEquals(new CanaryComparison.Cost(new BigDecimal("2.000000"), true), comparison.canary().cost());
        assertEquals(new CanaryComparison.RunTime(250L, 4, 0), comparison.canary().runTime());
        assertEquals("1.1.0", comparison.canary().version());
        assertEquals("1.0.0", comparison.baseline().version());
        assertEquals(
                new CanaryComparison.Difference(
                        new BigDecimal("-0.5000"), new BigDecimal("0.25"), new BigDecimal("-2.000000"), 150L),
                comparison.difference());
    }

    @Test
    void whatTheFactoryMergedAndNobodyReviewedIsLeftOutOfTheShare() {
        add(work, State.DONE, Acceptance.ACCEPTED, 0, "1", 60);
        add(work, State.DONE, Acceptance.NOT_REVIEWED, 0, "1", 60);

        assertEquals(
                new CanaryComparison.Accepted(1, 1, 0, 1, new BigDecimal("1.0000")), compare().canary().accepted());
    }

    @Test
    void openAndCancelledWorkIsInNoFigureAndCounted() {
        add(work, State.DONE, Acceptance.ACCEPTED, 0, "1", 60);
        add(work, State.OPEN, Acceptance.NOT_DECIDED, 3, "9", 900);
        add(work, State.OPEN, Acceptance.NOT_DECIDED, 3, "9", 900);
        add(work, State.CANCELLED, Acceptance.NOT_DECIDED, 3, "9", 900);

        var side = compare().canary();

        assertEquals(1, side.workItems());
        assertEquals(2, side.open());
        assertEquals(1, side.cancelled());
        assertEquals(new BigDecimal("0.00"), side.reworkRounds());
        assertEquals(new BigDecimal("1.000000"), side.cost().averageUsd());
        assertEquals(60L, side.runTime().averageSeconds());
    }

    @Test
    void withoutABaselineItSaysSoAndNothingIsCompared() {
        add(work, State.DONE, Acceptance.ACCEPTED, 0, "1", 60);
        add(work, State.DONE, Acceptance.ACCEPTED, 0, "1", 60);

        var comparison = compare();

        assertTrue(comparison.tooFew());
        assertEquals("NO_WORK", comparison.baseline().missing());
        assertEquals("1.0.0", comparison.baseline().version());
        assertNull(comparison.canary().missing());
        assertNull(comparison.baseline().cost().averageUsd());
        assertNull(comparison.baseline().accepted().share());
        assertEquals(new CanaryComparison.Difference(null, null, null, null), comparison.difference());
        // As far as nothing can be said about a role that was never released.
        assertNull(CanaryComparison.of(canary, null, work, before, outcomes, NOW).baseline().version());
    }

    @Test
    void runsWithoutATimeAreLeftOutAndCounted() {
        add(before, State.DONE, Acceptance.ACCEPTED, 0, "1", 60);
        var untimed = item(State.DONE, Acceptance.ACCEPTED, 0);
        // One of its three runs has a time, which alone would make it look fast.
        before.add(new RoleWork(untimed, 3, BigDecimal.ONE, true, Duration.ofSeconds(10), 2));
        assertEquals(new CanaryComparison.RunTime(60L, 1, 2), compare().baseline().runTime());

        before.removeFirst();
        add(work, State.DONE, Acceptance.ACCEPTED, 0, "1", 60);
        assertEquals(new CanaryComparison.RunTime(null, 0, 2), compare().baseline().runTime());
        assertNull(compare().difference().runSeconds());
        assertEquals(new BigDecimal("0.000000"), compare().difference().costUsd());
    }

    @Test
    void aCostThatIsALowerBoundIsNotCompared() {
        add(work, State.DONE, Acceptance.ACCEPTED, 0, "1", 60);
        before.add(new RoleWork(
                item(State.DONE, Acceptance.ACCEPTED, 0), 1, BigDecimal.TWO, false, Duration.ofSeconds(60), 0));

        assertEquals(new CanaryComparison.Cost(new BigDecimal("2.000000"), false), compare().baseline().cost());
        assertNull(compare().difference().costUsd());
        assertEquals(0L, compare().difference().runSeconds());
    }

    @Test
    void workWithoutARunThatCountsDoesNotCount() {
        work.add(new RoleWork(
                item(State.DONE, Acceptance.ACCEPTED, 1), 0, BigDecimal.ZERO, true, Duration.ZERO, 0));

        assertEquals(0, compare().canary().workItems());
        assertNull(compare().canary().reworkRounds());
    }

    @Test
    void showsThePeriodOfBothSides() {
        assertEquals(START, compare().canary().from());
        assertEquals(NOW, compare().canary().until());
        assertEquals(START.minus(Duration.ofDays(90)), compare().baseline().from());
        assertEquals(START, compare().baseline().until());

        canary.withdraw(
                "bob", "why", dev.asf.agentexecution.core.domain.model.CanaryFigures.NONE, START.plusSeconds(60));
        assertEquals(START.plusSeconds(60), compare().canary().until());
    }

    private CanaryComparison compare() {
        return CanaryComparison.of(canary, IN_USE, work, before, outcomes, NOW);
    }

    private void add(
            List<RoleWork> side, State state, Acceptance acceptance, int rounds, String cost, long seconds) {
        side.add(new RoleWork(
                item(state, acceptance, rounds), 1, new BigDecimal(cost), true, Duration.ofSeconds(seconds), 0));
    }

    private WorkItemId item(State state, Acceptance acceptance, int rounds) {
        var id = new WorkItemId(UUID.randomUUID());
        outcomes.put(id, new WorkOutcome(id, state, state == State.OPEN ? null : NOW, acceptance, rounds));
        return id;
    }
}
