package dev.asf.quality.api;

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
}
