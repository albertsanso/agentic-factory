package dev.asf.quality.core.domain.model;

import java.util.List;

/** What makes a repository match a search; {@code SearchCriterion} of the {@code api} says more. */
public sealed interface SearchCriterion {

    record Advisory(String id) implements SearchCriterion {}

    record Dependency(String ecosystem, String name, String version) implements SearchCriterion {}

    record Text(String text, List<String> paths) implements SearchCriterion {
        public Text {
            paths = List.copyOf(paths);
        }
    }
}
