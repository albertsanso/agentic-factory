package dev.asf.operations.core.domain.model;

import java.util.List;

/** What an agent says about an incident. All of it is a claim; {@code action} starts nothing. */
public record Report(
        String summary,
        boolean conclusive,
        List<Candidate> candidates,
        List<String> affectedServices,
        List<Suspect> suspectChanges,
        String action,
        String tried) {

    public Report {
        candidates = List.copyOf(candidates);
        affectedServices = List.copyOf(affectedServices);
        suspectChanges = List.copyOf(suspectChanges);
    }

    public record Candidate(String cause, String evidence) {}

    public record Suspect(String commit, String reason) {}
}
