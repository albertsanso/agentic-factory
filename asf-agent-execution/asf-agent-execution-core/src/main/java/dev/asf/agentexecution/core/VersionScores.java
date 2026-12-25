package dev.asf.agentexecution.core;

import dev.asf.quality.api.AgentEvaluations;

/** The scores of versions, as people see them. */
public class VersionScores {

    private final AgentEvaluations evaluations;

    public VersionScores(AgentEvaluations evaluations) {
        this.evaluations = evaluations;
    }

    public VersionScore of(String role, String version) {
        return VersionScore.of(evaluations.score(role, version));
    }
}
