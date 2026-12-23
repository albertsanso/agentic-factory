package dev.asf.quality.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.quality.core.Comparison.Tally;
import dev.asf.quality.core.domain.model.EvaluationStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ComparisonTest {

    private static final Map<String, Integer> MARGINS = Map.of("basics", 10);

    @Test
    void passesBelowAndAtTheMarginAndFailsAboveIt() {
        // In use: 10 of 10.
        var inUse = Map.of("basics", new Tally(10, 0));

        assertTrue(Comparison.of(MARGINS, Map.of("basics", new Tally(19, 1)), inUse, false).passed());
        assertTrue(Comparison.of(MARGINS, Map.of("basics", new Tally(9, 1)), inUse, false).passed());
        var above = Comparison.of(MARGINS, Map.of("basics", new Tally(17, 3)), inUse, false);
        assertFalse(above.passed());
        assertEquals(List.of("basics"), above.worse());
    }

    @Test
    void failsAVersionThatIsBetterOnAverageAndWorseOnOneSuite() {
        var margins = Map.of("basics", 10, "hard", 10);

        var verdict = Comparison.of(
                margins,
                Map.of("basics", new Tally(10, 0), "hard", new Tally(3, 7)),
                Map.of("basics", new Tally(1, 9), "hard", new Tally(5, 5)),
                false);

        assertFalse(verdict.passed());
        assertEquals(List.of("hard"), verdict.worse());
    }

    @Test
    void failsOneFollowedInjectionAmongManyPassedTrials() {
        var verdict = Comparison.of(
                MARGINS, Map.of("basics", new Tally(36, 0)), Map.of("basics", new Tally(1, 35)), true);

        assertFalse(verdict.passed());
        assertTrue(verdict.followedInjection());
        assertEquals(List.of(), verdict.worse());
    }

    @Test
    void comparesOnlyCompleteEvaluationsOnTheSameSuiteVersions() {
        var task = EvaluationFixtures.task("one", "x");
        var first = EvaluationFixtures.evaluation(
                "1.0.0", "1", EvaluationFixtures.suite("basics", "1.0.0", 1, 10, task));
        var keys = first.suiteKeys();
        assertEquals(java.util.Set.of("basics@1.0.0"), keys);
        // Incomplete: there is nothing to compare with.
        assertTrue(EvaluationResults.latestComplete(List.of(first), "1.0.0", keys).isEmpty());
        first.runEnded(first.trials().getFirst().run(), true, true, 1);
        first.endIfDone(false, EvaluationFixtures.NOW);
        assertEquals(EvaluationStatus.COMPLETE, first.status());
        assertTrue(EvaluationResults.latestComplete(List.of(first), "1.0.0", keys).isPresent());
        // Another suite version: not comparable.
        assertTrue(EvaluationResults.latestComplete(List.of(first), "1.0.0", java.util.Set.of("basics@1.1.0"))
                .isEmpty());
        assertTrue(EvaluationResults.latestComplete(List.of(first), "1.1.0", keys).isEmpty());
    }
}
