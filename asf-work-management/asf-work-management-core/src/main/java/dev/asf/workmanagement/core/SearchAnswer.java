package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.SearchMatch;
import dev.asf.workmanagement.core.domain.model.SearchState;
import java.util.List;

/**
 * What a search of one repository answered. {@code state} is never {@code WAITING}; {@code retryable} says that the same
 * search may answer later.
 */
public record SearchAnswer(
        SearchState state,
        String reason,
        List<SearchMatch> matches,
        boolean more,
        String vulnerabilityData,
        boolean retryable) {

    public SearchAnswer {
        matches = List.copyOf(matches);
    }
}
