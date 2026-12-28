package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/**
 * What an agent says about a failed build. All of it is what an agent claims: the commits that it suspects may not
 * exist, and {@code suspectedFlaky} is no proof of anything.
 */
public record Diagnosis(
        RunId runId,
        String cause,
        boolean suspectedFlaky,
        String explanation,
        List<Evidence> evidence,
        List<Suspect> suspectCommits,
        String suggestedFix,
        String tried) {

    public Diagnosis {
        evidence = List.copyOf(evidence);
        suspectCommits = List.copyOf(suspectCommits);
    }

    public record Evidence(String check, String file, int line, String text) {}

    public record Suspect(String commit, String reason) {}
}
