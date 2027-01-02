package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/** What an agent says about an incident in production. All of it is a claim. */
public record IncidentReport(
        RunId runId,
        String summary,
        boolean conclusive,
        List<Candidate> candidates,
        List<String> affectedServices,
        List<Suspect> suspectChanges,
        String action,
        String tried) {

    public IncidentReport {
        candidates = List.copyOf(candidates);
        affectedServices = List.copyOf(affectedServices);
        suspectChanges = List.copyOf(suspectChanges);
    }

    public record Candidate(String cause, String evidence) {}

    public record Suspect(String commit, String reason) {}
}
