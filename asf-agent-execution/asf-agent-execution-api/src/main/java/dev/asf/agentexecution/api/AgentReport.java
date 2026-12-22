package dev.asf.agentexecution.api;

import java.util.List;

/**
 * The latest report of one stage, taken apart. {@code output} is its text without the findings. A report of a
 * type without {@code suggestedTests} or {@code earlierFindings} has none of them. All of it is what an agent
 * wrote.
 */
public record AgentReport(
        String stage,
        String agentRole,
        String output,
        List<Finding> findings,
        List<String> suggestedTests,
        List<EarlierFinding> earlierFindings) {

    public AgentReport {
        findings = List.copyOf(findings);
        suggestedTests = List.copyOf(suggestedTests);
        earlierFindings = List.copyOf(earlierFindings);
    }

    /** {@code path} is empty for a finding about no file, {@code line} 0 for the whole file. */
    public record Finding(
            String severity, String category, String path, int line, String problem, String consequence) {}

    /** What the agent says became of the earlier finding {@code id}: {@code fixed} or not. */
    public record EarlierFinding(int id, boolean fixed, String reason) {}
}
