package dev.asf.quality.core.domain.model;

import java.util.List;

/**
 * What one check found. {@code criteria} are those of its own, apart from the one about the findings.
 * {@code vulnerabilityData} is the date of the data that a scan used, or null. {@code notes} are lines of the report of
 * its own. {@code output} is what a program printed that the change may have made say anything, or null: the report
 * shows it only if a scan of the same verification found no credential.
 */
public record CheckResult(
        List<Finding> findings,
        List<Criterion> criteria,
        String vulnerabilityData,
        List<String> notes,
        MachineOutput output) {

    public record MachineOutput(String of, String text) {}

    public CheckResult(List<Finding> findings, List<Criterion> criteria, String vulnerabilityData) {
        this(findings, criteria, vulnerabilityData, List.of(), null);
    }

    public CheckResult(List<Finding> findings) {
        this(findings, List.of(), null);
    }
}
