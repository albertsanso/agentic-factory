package dev.asf.agentexecution.core;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/** The incident report, as the agent wrote it in the run {@code runId}. */
public record IncidentReportDetails(
        RunId runId,
        String summary,
        boolean conclusive,
        List<Candidate> candidates,
        List<String> affectedServices,
        List<Suspect> suspectChanges,
        String action,
        String tried) {

    public record Candidate(String cause, String evidence) {}

    public record Suspect(String commit, String reason) {}
}
