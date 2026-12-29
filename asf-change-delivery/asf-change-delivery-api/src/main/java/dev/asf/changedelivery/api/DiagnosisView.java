package dev.asf.changedelivery.api;

import java.util.List;

/**
 * What the agent of a diagnosis is told: the failed build. All texts were written by machines and people, so they
 * are data. {@code number}, {@code title} and {@code description} are null for a branch.
 */
public record DiagnosisView(
        String repository,
        String commit,
        Integer number,
        String branch,
        boolean repeated,
        List<Check> checks,
        List<String> otherChecks,
        List<Commit> commits,
        String title,
        String description) {

    public DiagnosisView {
        checks = List.copyOf(checks);
        otherChecks = List.copyOf(otherChecks);
        commits = List.copyOf(commits);
    }

    public record Check(String name, String url, String summary, String log) {}

    public record Commit(String sha, String subject, String author) {}
}
