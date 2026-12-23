package dev.asf.quality.core;

import static dev.asf.quality.core.EvaluationFixtures.NOW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.EvaluationStatus;
import dev.asf.quality.core.domain.model.Trial;
import dev.asf.quality.core.domain.model.TrialStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EvaluationTest {

    private final Evaluation evaluation = EvaluationFixtures.evaluation(
            "1.1.0", "10",
            EvaluationFixtures.suite(
                    "basics", "1.0.0", 2, 10, EvaluationFixtures.task("one", null),
                    EvaluationFixtures.task("two", "x")));

    @Test
    void hasOneWaitingTrialPerTaskAndRepetition() {
        assertEquals(4, evaluation.trials().size());
        assertTrue(evaluation.trials().stream().allMatch(t -> t.status() == TrialStatus.WAITING));
        assertEquals(EvaluationStatus.RUNNING, evaluation.status());
        assertEquals(1, evaluation.getEvents().size());
    }

    @Test
    void movesATrialFromWaitingToItsGrade() {
        var run = evaluation.trials().getFirst().run();
        assertTrue(evaluation.started(run));
        assertFalse(evaluation.started(run));
        assertTrue(evaluation.runEnded(run, false, false, 1500));
        assertEquals(TrialStatus.ENDED, trial(run).status());
        // A repeated end changes nothing.
        assertFalse(evaluation.runEnded(run, false, false, 9999));
        assertFalse(evaluation.runEnded(run, true, false, 9999));
        assertEquals(1500, trial(run).durationMillis());

        var claimed = evaluation.claimGrading(NOW, NOW.plusSeconds(60)).orElseThrow();
        assertEquals(run, claimed.run());
        assertTrue(evaluation.claimGrading(NOW, NOW.plusSeconds(60)).isEmpty());
        // A grading whose process died is claimed again.
        assertTrue(evaluation.claimGrading(NOW.plusSeconds(61), NOW.plusSeconds(120)).isPresent());
        assertTrue(evaluation.graded(run, true, false));
        assertFalse(evaluation.graded(run, false, false));
        assertEquals(TrialStatus.PASSED, trial(run).status());
    }

    @Test
    void takesTheEndOfARunThatWasNotYetMarkedAsStarted() {
        var run = evaluation.trials().getFirst().run();

        assertTrue(evaluation.runEnded(run, false, false, 1));
        assertFalse(evaluation.started(run));
        assertEquals(TrialStatus.ENDED, trial(run).status());
    }

    @Test
    void failsATrialOfTheAgentAndRunsOneOfTheFactoryAgainAtMostThreeTimes() {
        var first = evaluation.trials().get(0).run();
        evaluation.runEnded(first, true, true, 1);
        assertEquals(TrialStatus.FAILED, trial(first).status());

        var id = evaluation.trials().get(1).id();
        for (int attempt = 1; attempt <= Trial.MAX_TRIES; attempt++) {
            var run = byId(id).run();
            assertTrue(evaluation.runEnded(run, true, false, 1));
            if (attempt < Trial.MAX_TRIES) {
                assertEquals(TrialStatus.WAITING, byId(id).status());
                assertNotEquals(run, byId(id).run());
                assertEquals(attempt, byId(id).earlierRuns().size());
            }
        }
        assertEquals(TrialStatus.NOT_GRADED, byId(id).status());
    }

    @Test
    void endsAsCompleteWhenEveryTrialPassedOrFailed() {
        evaluation.trials().forEach(t -> evaluation.runEnded(t.run(), true, true, 1));

        assertTrue(evaluation.endIfDone(true, NOW));
        assertEquals(EvaluationStatus.COMPLETE, evaluation.status());
        assertFalse(evaluation.endIfDone(true, NOW));
        assertEquals(2, evaluation.getEvents().size());
    }

    @Test
    void waitsForRunsAndGradingsAndEndsAsIncompleteAtTheLimit() {
        var run = evaluation.trials().getFirst().run();
        assertFalse(evaluation.endIfDone(false, NOW));
        evaluation.started(run);
        assertFalse(evaluation.endIfDone(true, NOW));
        evaluation.runEnded(run, true, true, 1);

        assertTrue(evaluation.endIfDone(true, NOW));

        assertEquals(EvaluationStatus.INCOMPLETE, evaluation.status());
        assertEquals("The limit of $10 was reached", evaluation.reason());
    }

    @Test
    void stopsAndContinuesKeepingWhatWasGraded() {
        var graded = evaluation.trials().get(0).run();
        evaluation.runEnded(graded, true, true, 1);
        var running = evaluation.trials().get(1).run();
        evaluation.started(running);
        var ended = evaluation.trials().get(2).run();
        evaluation.runEnded(ended, false, false, 1);
        evaluation.claimGrading(NOW, NOW.plusSeconds(60));

        assertTrue(evaluation.stop(NOW));
        assertFalse(evaluation.stop(NOW));
        assertEquals(EvaluationStatus.INCOMPLETE, evaluation.status());
        assertEquals(
                List.of(TrialStatus.FAILED, TrialStatus.WAITING, TrialStatus.ENDED, TrialStatus.WAITING),
                evaluation.trials().stream().map(Trial::status).toList());
        // The cancelled run counts for nothing, and another takes its place.
        assertFalse(evaluation.runEnded(running, false, false, 1));
        assertNotEquals(running, evaluation.trials().get(1).run());
        assertFalse(evaluation.graded(ended, true, false));

        assertTrue(evaluation.continueWith(new BigDecimal("20"), "bob"));
        assertFalse(evaluation.continueWith(new BigDecimal("20"), "bob"));
        assertEquals(EvaluationStatus.RUNNING, evaluation.status());
        assertEquals(new BigDecimal("20"), evaluation.limitUsd());
        assertEquals(TrialStatus.FAILED, evaluation.trials().get(0).status());
        assertEquals(TrialStatus.ENDED, evaluation.trials().get(2).status());
    }

    @Test
    void runsAnUngradedTrialAgainWhenContinued() {
        var id = evaluation.trials().getFirst().id();
        for (int attempt = 0; attempt < Trial.MAX_TRIES; attempt++) {
            evaluation.runEnded(byId(id).run(), true, false, 1);
        }
        evaluation.trials().stream()
                .filter(t -> t.status() == TrialStatus.WAITING)
                .forEach(t -> evaluation.runEnded(t.run(), true, true, 1));
        assertTrue(evaluation.endIfDone(false, NOW));
        assertEquals("1 trials could not be run or graded", evaluation.reason());

        evaluation.continueWith(BigDecimal.TEN, "bob");

        assertEquals(TrialStatus.WAITING, byId(id).status());
        assertEquals(0, byId(id).tries());
        assertEquals(3, byId(id).earlierRuns().size());
    }

    private Trial trial(UUID run) {
        return evaluation.trials().stream().filter(t -> t.run().equals(run)).findFirst().orElseThrow();
    }

    private Trial byId(UUID id) {
        return evaluation.trials().stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow();
    }
}
