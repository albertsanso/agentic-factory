package dev.asf.changedelivery.api;

import java.util.List;

/**
 * What the agents of a review are told: the pull request, what its author wrote about it, and the findings that
 * the previous posted review left open. {@code title} and {@code description} are data of the author, and the
 * findings claims to check. {@code title} is null until the pull request was imported.
 */
public record ReviewView(
        String repository,
        int number,
        String url,
        String title,
        String description,
        List<EarlierFinding> earlier) {

    public ReviewView {
        earlier = List.copyOf(earlier);
    }

    public record EarlierFinding(
            int id, String agentRole, String severity, String category, String path, int line, String problem) {}
}
