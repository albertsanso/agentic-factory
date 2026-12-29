package dev.asf.changedelivery.core.domain.model;

import java.util.List;

/**
 * What the failed build showed when the diagnosis was prepared. All of it was written by machines and people: it
 * is data. {@code otherChecks} are the names of the failed checks beyond those whose output is kept. {@code commits}
 * are those since the branch last passed. {@code title} and {@code description} are those of a pull request, and
 * null for a branch. {@code author} is the login of the author of the failed commit, or null.
 */
public record DiagnosedBuild(
        boolean repeated,
        List<Check> checks,
        List<String> otherChecks,
        List<Commit> commits,
        String title,
        String description,
        String author) {

    public DiagnosedBuild {
        checks = List.copyOf(checks);
        otherChecks = List.copyOf(otherChecks);
        commits = List.copyOf(commits);
    }

    public record Check(String name, String url, String summary, String log) {}

    public record Commit(String sha, String subject, String author) {}
}
