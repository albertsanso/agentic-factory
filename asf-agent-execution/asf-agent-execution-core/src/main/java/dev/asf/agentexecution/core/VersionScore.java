package dev.asf.agentexecution.core;

import dev.asf.quality.api.AgentEvaluations.Score;
import java.time.Instant;

/**
 * The graded trials that a version passed in its latest complete evaluation, over all suites. If {@code missing} says
 * why there is none ({@code NO_SUITE} or {@code NOT_EVALUATED}), all else is null.
 */
public record VersionScore(Integer passed, Integer graded, Instant at, String missing) {

    static VersionScore of(Score score) {
        if (score.at() == null) {
            return new VersionScore(null, null, null, score.hasSuite() ? "NOT_EVALUATED" : "NO_SUITE");
        }
        return new VersionScore(score.passed(), score.graded(), score.at(), null);
    }
}
