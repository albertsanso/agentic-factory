package dev.asf.quality.api;

import java.util.List;

/** The findings of one verification of a stage, the accepted ones included. */
public record VerificationRecord(String stage, Verdict verdict, List<FindingRecord> findings) {

    public VerificationRecord {
        findings = List.copyOf(findings);
    }
}
