package dev.asf.workmanagement.core.domain.model;

import java.time.Instant;
import java.util.List;

/**
 * Where the search of one repository stands. {@code reason} says why it is not known. {@code attempts} counts the
 * claims of this search, and until {@code claimedUntil} somebody else is not to make it.
 */
public record RepositorySearchState(
        SearchState state,
        String reason,
        List<SearchMatch> matches,
        boolean more,
        String vulnerabilityData,
        int attempts,
        Instant claimedUntil) {

    public RepositorySearchState {
        matches = List.copyOf(matches);
    }

    public static RepositorySearchState waiting() {
        return new RepositorySearchState(SearchState.WAITING, null, List.of(), false, null, 0, null);
    }

    public static RepositorySearchState unknown(String reason) {
        return new RepositorySearchState(SearchState.UNKNOWN, reason, List.of(), false, null, 0, null);
    }
}
