package dev.asf.quality.api;

import dev.asf.platform.kernel.Severity;

/**
 * One problem that a check of the factory found. {@code line} is 0 for a whole file. {@code acceptedBy} and
 * {@code acceptanceReason} are null unless a person accepted it as a false positive.
 */
public record FindingRecord(
        Severity severity,
        String category,
        String path,
        int line,
        String problem,
        String acceptedBy,
        String acceptanceReason) {}
