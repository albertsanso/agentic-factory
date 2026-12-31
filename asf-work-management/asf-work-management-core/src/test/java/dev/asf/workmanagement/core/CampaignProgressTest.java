package dev.asf.workmanagement.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.workmanagement.core.CampaignProgress.Target;
import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import dev.asf.workmanagement.core.domain.model.StopCause;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CampaignProgressTest {

    private static final CampaignLimits LIMITS = new CampaignLimits(3, 10, 30);

    private static Target pilot(String name, TargetState state) {
        return new Target(name, "p", true, false, state, false);
    }

    private static Target other(String name, TargetState state) {
        return new Target(name, "p", false, false, state, false);
    }

    private static StopCause stops(Target... targets) {
        return CampaignProgress.stops(List.of(targets), LIMITS, BigDecimal.ZERO, null);
    }

    private static List<String> starts(CampaignLimits limits, Map<String, Integer> elsewhere, Target... targets) {
        return CampaignProgress.startable(List.of(targets), limits, elsewhere, Set.of()).stream()
                .map(Target::repository)
                .toList();
    }

    @Test
    void theOthersStartOnlyOnceThePilotIsDoneCancelledOrBlocked() {
        for (var unfinished : List.of(TargetState.WAITING, TargetState.IN_PROGRESS, TargetState.IN_REVIEW)) {
            assertFalse(CampaignProgress.pilotOver(List.of(pilot("a", unfinished))), unfinished.name());
        }
        for (var finished : List.of(
                TargetState.MERGED, TargetState.NO_CHANGE, TargetState.BLOCKED, TargetState.CANCELLED)) {
            assertTrue(CampaignProgress.pilotOver(List.of(pilot("a", finished))), finished.name());
        }
        assertEquals(
                List.of("p"),
                starts(LIMITS, Map.of(), pilot("p", TargetState.WAITING), other("a", TargetState.WAITING)));
        assertEquals(
                List.of(),
                starts(LIMITS, Map.of(), pilot("p", TargetState.IN_REVIEW), other("a", TargetState.WAITING)));
        assertEquals(
                List.of("a", "b"),
                starts(LIMITS, Map.of(), pilot("p", TargetState.MERGED), other("b", TargetState.WAITING),
                        other("a", TargetState.WAITING)));
    }

    @Test
    void stopsOnlyAboveTheLimitAndOnlyOnceThePilotIsOver() {
        // A pilot that failed stops it; one that is still going on does not.
        assertEquals(StopCause.FAILURES, stops(pilot("a", TargetState.BLOCKED), other("b", TargetState.WAITING)));
        assertNull(stops(pilot("a", TargetState.BLOCKED), pilot("b", TargetState.IN_PROGRESS)));
        assertEquals(StopCause.FAILURES, stops(pilot("a", TargetState.CANCELLED)));
        assertNull(stops(pilot("a", TargetState.MERGED), pilot("b", TargetState.NO_CHANGE)));
        // 3 of 10 is exactly 30 %, 2 of 5 is above it.
        var at = new java.util.ArrayList<Target>();
        for (int i = 0; i < 10; i++) {
            at.add(other("r" + i, i < 3 ? TargetState.BLOCKED : TargetState.MERGED));
        }
        assertNull(CampaignProgress.stops(at, LIMITS, BigDecimal.ZERO, null));
        assertEquals(
                StopCause.FAILURES,
                stops(pilot("a", TargetState.MERGED), other("b", TargetState.BLOCKED),
                        other("c", TargetState.CANCELLED), other("d", TargetState.MERGED),
                        other("e", TargetState.MERGED), other("f", TargetState.IN_PROGRESS)));
    }

    @Test
    void excusedFailuresCountInTheDenominatorAlone() {
        var excused = new Target("a", "p", true, true, TargetState.BLOCKED, false);

        assertNull(stops(excused));
        var failures = CampaignProgress.failures(List.of(excused, other("b", TargetState.BLOCKED)));
        assertEquals(1, failures.failed());
        assertEquals(2, failures.ended());
    }

    @Test
    void aBlockedTargetThatGoesOnCountsNoMore() {
        assertNull(stops(pilot("a", TargetState.MERGED), other("b", TargetState.IN_PROGRESS)));
    }

    @Test
    void limitsOpenWorkPerProjectOverAllCampaignsAndInAll() {
        var limits = new CampaignLimits(2, 3, 30);
        var targets = new Target[] {
            new Target("a", "one", true, false, TargetState.WAITING, false),
            new Target("b", "one", true, false, TargetState.WAITING, false),
            new Target("c", "two", true, false, TargetState.WAITING, false),
            new Target("d", "two", true, false, TargetState.WAITING, false)
        };

        assertEquals(List.of("a", "b", "c"), starts(limits, Map.of(), targets));
        // Another campaign holds a place in the first project, and the next one of the second one starts instead.
        assertEquals(List.of("a", "c", "d"), starts(limits, Map.of("one", 1), targets));
        assertEquals(List.of(), starts(limits, Map.of("one", 2, "two", 2), targets));
    }

    @Test
    void blockedWorkTakesAPlaceOnlyWithAnOpenPullRequest() {
        var limits = new CampaignLimits(1, 10, 100);
        var without = new Target("a", "p", true, false, TargetState.BLOCKED, false);
        var with = new Target("a", "p", true, false, TargetState.BLOCKED, true);

        assertEquals(List.of("b"), starts(limits, Map.of(), without, other("b", TargetState.WAITING)));
        assertEquals(List.of(), starts(limits, Map.of(), with, other("b", TargetState.WAITING)));
    }

    @Test
    void aRepositoryThatCannotStartHoldsUpNoOther() {
        var targets = List.of(pilot("a", TargetState.WAITING), pilot("b", TargetState.WAITING));

        var start = CampaignProgress.startable(targets, new CampaignLimits(1, 1, 30), Map.of(), Set.of("a"));

        assertEquals(List.of("b"), start.stream().map(Target::repository).toList());
    }

    @Test
    void stopsOnceTheKnownCostReachesTheBudget() {
        var targets = List.of(pilot("a", TargetState.IN_PROGRESS));

        assertNull(CampaignProgress.stops(targets, LIMITS, new BigDecimal("9.99"), BigDecimal.TEN));
        assertEquals(
                StopCause.BUDGET,
                CampaignProgress.stops(targets, LIMITS, new BigDecimal("10.00"), BigDecimal.TEN));
    }

    @Test
    void everyTargetEndedOrLeftOut() {
        assertTrue(CampaignProgress.allEnded(List.of(
                pilot("a", TargetState.MERGED), other("b", TargetState.CANCELLED),
                other("c", TargetState.LEFT_OUT), other("d", TargetState.NO_CHANGE))));
        assertFalse(CampaignProgress.allEnded(List.of(pilot("a", TargetState.BLOCKED))));
        assertFalse(CampaignProgress.allEnded(List.of(pilot("a", TargetState.WAITING))));
    }
}
