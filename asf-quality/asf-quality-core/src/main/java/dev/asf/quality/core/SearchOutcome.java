package dev.asf.quality.core;

import java.util.List;

/** What one search of a repository found, as {@link RepositoryFind} reads it. */
public record SearchOutcome(
        Status status,
        List<Match> matches,
        boolean more,
        String reason,
        String vulnerabilityData,
        boolean retryable) {

    public enum Status {
        FOUND,
        NOT_FOUND,
        UNKNOWN
    }

    public record Match(String path, String name, String version) {}

    static SearchOutcome unknown(String reason, boolean retryable) {
        return new SearchOutcome(Status.UNKNOWN, List.of(), false, reason, null, retryable);
    }
}
