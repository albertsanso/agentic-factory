package dev.asf.quality.core.domain.model;

import java.util.List;

/** How a repository measures coverage: what to run, and where the report is and of what format. */
public record CoverageRule(List<String> command, String report, Format format) {

    public enum Format {
        JACOCO,
        LCOV
    }

    public CoverageRule {
        command = List.copyOf(command);
    }
}
