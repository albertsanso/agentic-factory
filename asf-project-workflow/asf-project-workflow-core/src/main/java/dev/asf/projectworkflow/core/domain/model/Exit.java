package dev.asf.projectworkflow.core.domain.model;

import java.util.List;

/**
 * What a stage must meet before the work goes on: the {@code checks} that the factory runs, the lowest severity of a
 * finding that holds the stage, and the minimum coverage of the changed files in percent, or null for none. The
 * checks are sorted and listed once, as their order says nothing.
 */
public record Exit(List<String> checks, String failOn, Integer minCoverage) {

    public Exit {
        checks = checks.stream().sorted().distinct().toList();
    }
}
