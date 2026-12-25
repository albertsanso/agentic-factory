package dev.asf.quality.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.quality.core.application.findscore.FindScoreQuery;
import dev.asf.quality.core.application.findscore.FindScoreQueryHandler;
import dev.asf.quality.core.domain.model.Evaluation;
import dev.asf.quality.core.domain.model.EvaluationStatus;
import dev.asf.quality.core.domain.model.Suite;
import dev.asf.quality.core.domain.model.Trial;
import dev.asf.quality.core.domain.model.TrialStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FindScoreQueryHandlerTest {

    private static final Instant NOW = EvaluationFixtures.NOW;
    private static final Suite BASICS =
            EvaluationFixtures.suite("basics", "1.0.0", 3, 5, EvaluationFixtures.task("one", null));
    private static final Suite MORE =
            EvaluationFixtures.suite("more", "1.0.0", 1, 5, EvaluationFixtures.task("two", null));

    private static final SuiteCatalogue SUITES = new SuiteCatalogue(
            List.of(new DeclaredSuite(
                    "coder/basics/1.0.0", "coder", "basics", "1.0.0", Map.of(),
                    List.of(new DeclaredSuite.DeclaredTask(
                            "coder/basics/1.0.0/one",
                            "one",
                            Map.of(
                                    "repository", "golden", "commit", "a".repeat(40), "instructions", "Do it",
                                    "test", List.of("true"), "injection", "x"),
                            Map.of())),
                    "hash")),
            Set.of("coder", "tester"),
            Set.of("coder", "tester"));

    private final EvaluationFixtures.InMemory evaluations = new EvaluationFixtures.InMemory();

    @Test
    void aRoleWithoutASuiteHasNoScore() {
        assertEquals(new Score(false, 0, 0, null), score("tester", "1.0.0"));
    }

    @Test
    void onlyACompleteEvaluationIsAScore() {
        evaluation("1.0.0", EvaluationStatus.RUNNING, null, TrialStatus.PASSED);
        evaluation("1.0.0", EvaluationStatus.INCOMPLETE, NOW, TrialStatus.PASSED);
        evaluation("1.1.0", EvaluationStatus.COMPLETE, NOW, TrialStatus.PASSED);

        assertEquals(new Score(true, 0, 0, null), score("coder", "1.0.0"));
    }

    @Test
    void ofTwoCompleteOnesTheLaterCounts() {
        evaluation("1.0.0", EvaluationStatus.COMPLETE, NOW.plusSeconds(60), TrialStatus.PASSED, TrialStatus.FAILED);
        evaluation("1.0.0", EvaluationStatus.COMPLETE, NOW, TrialStatus.PASSED, TrialStatus.PASSED);

        assertEquals(new Score(true, 1, 2, NOW.plusSeconds(60)), score("coder", "1.0.0"));
    }

    @Test
    void trialsThatWereNotGradedAreLeftOutAndAllSuitesCount() {
        evaluation(
                "1.0.0", EvaluationStatus.COMPLETE, NOW, TrialStatus.PASSED, TrialStatus.NOT_GRADED, TrialStatus.FAILED,
                TrialStatus.PASSED);

        // The last one is of the other suite.
        assertEquals(new Score(true, 2, 3, NOW), score("coder", "1.0.0"));
    }

    /** The first trials are of one suite, and a fourth one of the other. */
    private void evaluation(String version, EvaluationStatus status, Instant endedAt, TrialStatus... results) {
        var trials = new ArrayList<Trial>();
        for (int i = 0; i < results.length; i++) {
            var suite = i < BASICS.runs() ? BASICS : MORE;
            trials.add(new Trial(
                    UUID.randomUUID(), suite.name(), suite.tasks().getFirst().name(), i + 1, results[i],
                    UUID.randomUUID(), 1, List.of(), 0, false, null));
        }
        evaluations.add(Evaluation.createExisting(
                UUID.randomUUID(), "coder", version, List.of(BASICS.ref(), MORE.ref()), BigDecimal.TEN, "ann", NOW,
                status, status == EvaluationStatus.INCOMPLETE ? "It was stopped" : null, endedAt, trials));
    }

    private Score score(String role, String version) {
        return new FindScoreQueryHandler(evaluations, SUITES)
                .handle(new FindScoreQuery(role, version))
                .getResponse();
    }
}
