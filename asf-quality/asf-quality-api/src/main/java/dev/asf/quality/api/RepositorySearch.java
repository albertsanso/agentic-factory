package dev.asf.quality.api;

import java.util.UUID;

/**
 * Searches one repository that the execution service knows, in a sandbox of the scanner image and without a model. It
 * returns when the search has ended, which can take minutes, so it is called outside any transaction. It does not
 * throw for a search that could not be made: the result says so.
 */
public interface RepositorySearch {

    /** {@code searchId} and {@code attempt} name the sandbox, which replaces one that the same pair left. */
    SearchResult search(UUID searchId, int attempt, String repository, SearchCriterion criterion);
}
