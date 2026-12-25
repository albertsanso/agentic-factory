package dev.asf.quality.api;

import java.time.Instant;
import java.util.Optional;

/** What the evaluations say about a version, for the release of agent versions. */
public interface AgentEvaluations {

    /**
     * How {@code version} stands on the current suites of the role. {@code released} is the version in use that it is
     * compared with; with null, only {@code evaluated} and {@code hasSuite} are answered.
     */
    Standing standing(String role, String version, String released);

    /**
     * {@code hasSuite} is false for a role without a suite, which has nothing to pass. {@code evaluated} says whether
     * the version has a complete evaluation, {@code passed} whether it passed against the version in use, and
     * {@code reason} why not.
     */
    record Standing(boolean hasSuite, boolean evaluated, boolean passed, String reason) {}

    /** What the latest complete evaluation of the version came to, whatever suites it had. */
    Score score(String role, String version);

    /**
     * How many of the {@code graded} trials {@code passed}, over all suites, and when the evaluation ended. {@code at} is
     * null, and the numbers 0, for a role without a suite ({@code hasSuite} is false) and a version without a complete
     * evaluation.
     */
    record Score(boolean hasSuite, int passed, int graded, Instant at) {}

    /**
     * Why an evaluation of the version cannot be asked for, or empty. Whether the repositories of the suites are
     * configured is only known when it is asked for.
     */
    Optional<String> whyNotEvaluated(String role, String version);
}
