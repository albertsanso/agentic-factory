package dev.asf.agentexecution.core;

import java.util.List;

/**
 * The latest report of one stage, taken apart. {@code output} is its text without the findings. All of it is what
 * an agent wrote.
 */
public record ReportDetails(
        String stage,
        String agentRole,
        String output,
        List<Finding> findings,
        List<String> suggestedTests,
        List<EarlierFinding> earlierFindings) {

    public ReportDetails {
        findings = List.copyOf(findings);
        suggestedTests = List.copyOf(suggestedTests);
        earlierFindings = List.copyOf(earlierFindings);
    }

    public record Finding(
            String severity, String category, String path, int line, String problem, String consequence) {}

    public record EarlierFinding(int id, boolean fixed, String reason) {}
}
