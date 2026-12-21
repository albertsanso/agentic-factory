package dev.asf.quality.core;

import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.domain.model.Acceptance;
import dev.asf.quality.core.domain.model.Verification;
import dev.asf.quality.core.domain.port.AcceptedFindingRepository;
import dev.asf.quality.core.domain.port.VerificationRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The verifications of a work item with the content of their check reports. */
public class VerificationHistory {

    private final VerificationRepository verifications;
    private final ArtifactStore artifacts;
    private final AcceptedFindingRepository accepted;

    public VerificationHistory(
            VerificationRepository verifications, ArtifactStore artifacts, AcceptedFindingRepository accepted) {
        this.verifications = verifications;
        this.artifacts = artifacts;
        this.accepted = accepted;
    }

    /** In the order in which they were requested. */
    public List<VerificationDetails> of(WorkItemId workItemId) {
        Map<String, Acceptance> acceptances = accepted.findByWorkItem(workItemId).stream()
                .collect(Collectors.toMap(a -> a.fingerprint(), a -> a.acceptance()));
        return verifications.findByWorkItem(workItemId).stream()
                .map(verification -> details(verification, acceptances))
                .toList();
    }

    private VerificationDetails details(Verification verification, Map<String, Acceptance> acceptances) {
        var report = verification.artifactId() == null
                ? new CheckReport("", false, List.of(), List.of(), null)
                : CheckReports.read(artifacts.find(verification.artifactId()).orElseThrow().content());
        var findings = report.findings().stream()
                .map(finding -> acceptances.containsKey(finding.fingerprint())
                        ? finding.accepted(acceptances.get(finding.fingerprint()))
                        : finding)
                .toList();
        return new VerificationDetails(
                verification.id(),
                verification.runId(),
                verification.stage(),
                verification.status(),
                verification.requestedAt(),
                verification.finishedAt(),
                verification.reason(),
                report.criteria(),
                findings,
                report.vulnerabilityData());
    }
}
