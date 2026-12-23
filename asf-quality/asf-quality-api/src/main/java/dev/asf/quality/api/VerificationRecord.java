package dev.asf.quality.api;

import java.util.List;

/** The findings of one verification of a stage, the accepted ones included, and the criteria that it checked. */
public record VerificationRecord(
        String stage, Verdict verdict, List<FindingRecord> findings, List<CriterionRecord> criteria) {

    public VerificationRecord {
        findings = List.copyOf(findings);
        criteria = List.copyOf(criteria);
    }

    public VerificationRecord(String stage, Verdict verdict, List<FindingRecord> findings) {
        this(stage, verdict, findings, List.of());
    }
}
