package dev.asf.agentexecution.core;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/** The diagnosis of a failed build, as the agent wrote it in the run {@code runId}. */
public record DiagnosisDetails(
        RunId runId,
        String cause,
        boolean suspectedFlaky,
        String explanation,
        List<Evidence> evidence,
        List<Suspect> suspectCommits,
        String suggestedFix,
        String tried) {

    public record Evidence(String check, String file, int line, String text) {}

    public record Suspect(String commit, String reason) {}
}
