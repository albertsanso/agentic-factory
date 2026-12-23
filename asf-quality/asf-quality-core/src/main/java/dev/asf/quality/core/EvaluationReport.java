package dev.asf.quality.core;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One evaluation as a person reads it. {@code verdict} is {@code PASSED} or {@code FAILED} only for a complete one that
 * can be compared with the released version, or that followed an injected instruction, and null otherwise.
 * {@code worseSuites} names the suites on which it lost more than the margin. {@code inUse} is the evaluation of the
 * released version that it is compared with, or null. {@code evaluationsOfVersion} counts every evaluation of the
 * version, as repeating until it passes is possible.
 */
public record EvaluationReport(
        UUID id,
        String role,
        String version,
        String status,
        String reason,
        BigDecimal limitUsd,
        BigDecimal costUsd,
        String requester,
        Instant createdAt,
        Instant endedAt,
        String verdict,
        List<String> worseSuites,
        boolean followedInjection,
        int evaluationsOfVersion,
        List<SuiteReport> suites,
        InUse inUse) {

    /**
     * The results of one suite. {@code passRate} is between 0 and 1 and null without a graded trial;
     * {@code durationMillis} adds up the runs.
     */
    public record SuiteReport(
            String name,
            String version,
            int margin,
            int passed,
            int failed,
            int notGraded,
            int open,
            Double passRate,
            BigDecimal costUsd,
            long durationMillis,
            List<FailedTask> failedTasks,
            List<String> followedInjections) {}

    public record FailedTask(String task, int failedRuns, int runs) {}

    /** The complete evaluation of the released version on the same suite versions. */
    public record InUse(UUID evaluationId, String version, Instant evaluatedAt, List<SuiteReport> suites) {}
}
