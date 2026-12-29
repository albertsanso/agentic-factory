package dev.asf.orchestrator.core.domain.model;

import java.util.List;

/**
 * The failed build of a diagnosis, as the agent is told of it. All texts were written by machines and people.
 * {@code title} and {@code description} are those of a pull request, null for a branch.
 */
public record BrokenBuild(
        String commit,
        boolean pullRequest,
        boolean repeated,
        List<Check> checks,
        List<String> otherChecks,
        List<Commit> commits,
        String title,
        String description) {

    public BrokenBuild {
        checks = List.copyOf(checks);
        otherChecks = List.copyOf(otherChecks);
        commits = List.copyOf(commits);
    }

    public record Check(String name, String summary, String log) {}

    public record Commit(String sha, String subject, String author) {}
}
