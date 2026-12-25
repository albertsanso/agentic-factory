package dev.asf.agentexecution.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.domain.event.AgentCanaryEndedEvent;
import dev.asf.agentexecution.core.domain.event.AgentCanaryStartedEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class AgentCanaryTest {

    private static final Instant LATER = Instant.EPOCH.plusSeconds(60);
    private static final CanaryRules RULES = new CanaryRules(10, 40, 30);
    private static final CanaryFigures FAILING = figures(10, 5, 10, 0, "1");

    @Test
    void runsForItsRepositoriesFromTheStart() {
        var canary = started();

        assertEquals(CanaryStatus.RUNNING, canary.status());
        assertTrue(canary.covers("demo"));
        assertFalse(canary.covers("other"));
        assertNull(canary.figures());
        var event = assertInstanceOf(AgentCanaryStartedEvent.class, canary.getEvents().getLast());
        assertEquals("coder", event.role());
        assertEquals("1.1.0", event.version());
        assertEquals("ann", event.actor());
        assertFalse(event.evaluated());
    }

    @Test
    void endsAsReleased() {
        var canary = started();

        canary.released("bob", FAILING, LATER);

        var event = ended(canary, CanaryStatus.RELEASED);
        assertEquals("bob", canary.endedBy());
        assertEquals("bob", event.actor());
        assertNull(canary.exceeded());
        assertEquals(FAILING, canary.figures());
    }

    @Test
    void endsAsWithdrawnWithAReason() {
        var canary = started();
        assertThrows(IllegalArgumentException.class, () -> canary.withdraw("bob", " ", FAILING, LATER));
        assertEquals(CanaryStatus.RUNNING, canary.status());

        canary.withdraw("bob", "Too slow", FAILING, LATER);

        var event = ended(canary, CanaryStatus.WITHDRAWN);
        assertEquals("bob", event.actor());
        assertEquals("Too slow", canary.endReason());
    }

    @Test
    void fallsBackByItselfAndRecordsTheLimitAndTheFigures() {
        var canary = started();

        assertTrue(canary.judge(FAILING, LATER));

        var event = ended(canary, CanaryStatus.FELL_BACK);
        assertNull(event.actor());
        assertNull(canary.endedBy());
        assertEquals(CanaryLimit.BLOCKED_WORK_ITEMS, event.exceeded());
        assertEquals(CanaryLimit.BLOCKED_WORK_ITEMS, canary.exceeded());
        assertEquals(FAILING, event.figures());
        assertEquals(FAILING, canary.figures());
    }

    @Test
    void anEndedCanaryRefusesEverythingAndCoversNothing() {
        List<Consumer<AgentCanary>> endings = List.of(
                canary -> canary.released("bob", FAILING, LATER),
                canary -> canary.withdraw("bob", "why", FAILING, LATER),
                canary -> canary.judge(FAILING, LATER));
        for (var ending : endings) {
            var canary = started();
            ending.accept(canary);
            var status = canary.status();
            var events = canary.getEvents().size();

            for (var again : endings) {
                assertThrows(IllegalStateException.class, () -> again.accept(canary));
            }

            assertEquals(status, canary.status());
            assertEquals(events, canary.getEvents().size());
            assertFalse(canary.covers("demo"));
        }
    }

    @Test
    void aFigureAtItsLimitIsNotAboveIt() {
        assertNull(judged(figures(10, 4, 10, 3, "20.00")));

        assertEquals(CanaryLimit.BLOCKED_WORK_ITEMS, judged(figures(10, 5, 10, 0, "0")));
        assertEquals(CanaryLimit.BLOCKED_WORK_ITEMS, judged(figures(12, 5, 12, 0, "0")));
        assertEquals(CanaryLimit.FAILED_RUNS, judged(figures(10, 4, 10, 4, "0")));
        assertEquals(CanaryLimit.AVERAGE_COST, judged(figures(10, 0, 10, 0, "20.01")));
    }

    @Test
    void goesOnBelowTheNumberOfWorkItemsWhateverTheFigures() {
        assertNull(judged(figures(9, 9, 9, 9, "900")));
        assertNull(judged(CanaryFigures.NONE));
    }

    @Test
    void refusesToStartWithoutARepositoryOrAnAmount() {
        assertThrows(IllegalArgumentException.class, () -> start(List.of(), "2"));
        assertThrows(IllegalArgumentException.class, () -> start(List.of("demo"), "0"));
        assertThrows(IllegalArgumentException.class, () -> new CanaryRules(0, 40, 30));
        assertThrows(IllegalArgumentException.class, () -> new CanaryRules(1, 101, 30));
        assertThrows(IllegalArgumentException.class, () -> new CanaryRules(1, 40, -1));
    }

    @Test
    void theAverageIsPerWorkItem() {
        assertEquals(0, new BigDecimal("2.5").compareTo(figures(2, 0, 4, 0, "5").averageCostUsd()));
        assertNull(CanaryFigures.NONE.averageCostUsd());
    }

    /** The limit that ends a canary with these figures, or null if it goes on. */
    private static CanaryLimit judged(CanaryFigures figures) {
        var canary = started();
        assertEquals(canary.judge(figures, LATER), canary.status() == CanaryStatus.FELL_BACK);
        return canary.exceeded();
    }

    private static AgentCanaryEndedEvent ended(AgentCanary canary, CanaryStatus outcome) {
        assertEquals(outcome, canary.status());
        assertEquals(LATER, canary.endedAt());
        assertEquals(2, canary.getEvents().size());
        var event = assertInstanceOf(AgentCanaryEndedEvent.class, canary.getEvents().getLast());
        assertEquals(outcome, event.outcome());
        return event;
    }

    private static CanaryFigures figures(int workItems, int blocked, int runs, int failed, String cost) {
        return new CanaryFigures(workItems, blocked, runs, failed, new BigDecimal(cost));
    }

    private static AgentCanary started() {
        return start(List.of("demo", "api"), "2");
    }

    private static AgentCanary start(List<String> repositories, String limitUsd) {
        return AgentCanary.start(
                "coder", new AgentVersionNumber(1, 1, 0), repositories, RULES, new BigDecimal(limitUsd), "ann",
                "It reads better", false, Instant.EPOCH);
    }
}
