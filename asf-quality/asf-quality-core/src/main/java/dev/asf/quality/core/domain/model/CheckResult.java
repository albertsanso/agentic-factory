package dev.asf.quality.core.domain.model;

import java.util.List;

/**
 * What one check found. {@code criteria} are those of its own, apart from the one about the findings.
 * {@code vulnerabilityData} is the date of the data that a scan used, or null.
 */
public record CheckResult(List<Finding> findings, List<Criterion> criteria, String vulnerabilityData) {

    public CheckResult(List<Finding> findings) {
        this(findings, List.of(), null);
    }
}
