package dev.asf.orchestrator.core.domain.model;

import java.util.List;

/**
 * The pull request of a review, as one agent is told of it: what its author wrote, and the findings of that agent's
 * role that the previous review left open.
 */
public record ReviewedPullRequest(String title, String description, List<EarlierFinding> earlier) {

    public ReviewedPullRequest {
        earlier = List.copyOf(earlier);
    }

    public record EarlierFinding(int id, String severity, String category, String path, int line, String problem) {}
}
