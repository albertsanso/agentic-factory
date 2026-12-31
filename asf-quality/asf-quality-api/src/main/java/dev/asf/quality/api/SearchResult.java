package dev.asf.quality.api;

import java.util.List;

/**
 * What one search of a repository found. {@code UNKNOWN} says that the repository could not be searched completely,
 * with the {@code reason}; it is never taken for one without a match.
 *
 * @param matches files, at most 50, and {@code more} that there are further ones
 * @param vulnerabilityData the day of the data that an advisory was looked up in, or null
 * @param retryable whether the same search may answer later
 */
public record SearchResult(
        Outcome outcome,
        List<Match> matches,
        boolean more,
        String reason,
        String vulnerabilityData,
        boolean retryable) {

    public enum Outcome {
        FOUND,
        NOT_FOUND,
        UNKNOWN
    }

    /** {@code name} and {@code version} are empty if there is none or it cannot be told. */
    public record Match(String path, String name, String version) {}
}
