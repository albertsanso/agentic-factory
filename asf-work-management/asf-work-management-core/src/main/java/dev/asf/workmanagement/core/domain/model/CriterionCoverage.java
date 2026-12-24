package dev.asf.workmanagement.core.domain.model;

import java.util.List;

/** What the Tester said about a criterion when a work item was done. {@code tests} is empty if none covers it. */
public record CriterionCoverage(boolean covered, List<String> tests) {

    public CriterionCoverage {
        tests = List.copyOf(tests);
    }
}
