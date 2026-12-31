package dev.asf.quality.api;

import java.util.List;

/** What makes a repository match a search. */
public sealed interface SearchCriterion {

    /** A known vulnerability by its CVE or GHSA ID. */
    record Advisory(String id) implements SearchCriterion {}

    /**
     * A dependency by its ecosystem ({@code Maven} or {@code npm}) and name.
     *
     * @param version the version that is not a match, or empty
     */
    record Dependency(String ecosystem, String name, String version) implements SearchCriterion {}

    /** @param paths glob patterns of the files to search, or none for all */
    record Text(String text, List<String> paths) implements SearchCriterion {}
}
