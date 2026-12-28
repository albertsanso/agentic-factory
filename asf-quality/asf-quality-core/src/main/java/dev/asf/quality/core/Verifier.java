package dev.asf.quality.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.quality.core.domain.model.Acceptance;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.domain.model.Criterion;
import dev.asf.quality.core.domain.model.Finding;
import dev.asf.quality.core.domain.model.Verification;
import dev.asf.quality.core.domain.port.AcceptedFindingRepository;
import dev.asf.quality.core.domain.port.FactoryCheck;
import dev.asf.workmanagement.api.WorkItemApi;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Checks the exit criteria of a stage: the findings that the agent of the stage reported, and those of the checks of
 * the factory. The system decides, not the verdict of the agent. A criterion is met only if its check ran.
 */
public class Verifier {

    private final List<FactoryCheck> checks;
    private final ArtifactStore artifacts;
    private final StageResults results;
    private final WorkItemApi workItems;
    private final AcceptedFindingRepository accepted;

    public Verifier(
            List<FactoryCheck> checks,
            ArtifactStore artifacts,
            StageResults results,
            WorkItemApi workItems,
            AcceptedFindingRepository accepted) {
        this.checks = List.copyOf(checks);
        this.artifacts = artifacts;
        this.results = results;
        this.workItems = workItems;
        this.accepted = accepted;
    }

    /**
     * @throws CheckUnavailableException if a check can be tried again
     * @throws CheckBrokenException if a check cannot run
     */
    public CheckReport verify(Verification verification) {
        var criteria = verification.criteria();
        requireImplemented(verification);
        var workItem = workItems.find(verification.workItemId()).orElseThrow();
        Optional<CodeChange> change = results.of(verification.workItemId()).changes();
        var context = new CheckContext(verification, verification.workItemId(), workItem.repository(), change);

        var factory = new ArrayList<Finding>();
        var measured = new ArrayList<Criterion>();
        String vulnerabilityData = null;
        var notes = new ArrayList<String>();
        var printed = new ArrayList<CheckResult.MachineOutput>();
        for (var check : checks) {
            if (check.applies(criteria)) {
                var result = check.run(context);
                factory.addAll(result.findings());
                measured.addAll(result.criteria());
                vulnerabilityData = result.vulnerabilityData() != null ? result.vulnerabilityData() : vulnerabilityData;
                notes.addAll(result.notes());
                if (result.output() != null) {
                    printed.add(result.output());
                }
            }
        }

        Map<String, Acceptance> acceptances = accepted.findByWorkItem(verification.workItemId()).stream()
                .collect(Collectors.toMap(a -> a.fingerprint(), a -> a.acceptance()));
        var findings = factory.stream()
                .map(finding -> acceptances.containsKey(finding.fingerprint())
                        ? finding.accepted(acceptances.get(finding.fingerprint()))
                        : finding)
                .toList();

        var all = new ArrayList<Criterion>();
        var failOn = criteria.failOn();
        var ofAgent = agentFindings(verification).stream()
                .filter(finding -> finding.severity().atLeast(failOn))
                .toList();
        all.add(findingsCriterion("report of the agent", failOn.label(), ofAgent.size()));
        // The criteria that no finding can stand for, so that nobody can accept what they refuse.
        var withoutFindings = Set.of(QualityCheck.TEST_ONLY, QualityCheck.COVERAGE_GAIN, QualityCheck.END_TO_END);
        for (var check : Arrays.stream(QualityCheck.values())
                .filter(criteria.checks()::contains)
                .filter(check -> !withoutFindings.contains(check))
                .toList()) {
            var open = findings.stream()
                    .filter(f -> f.category().equals(check.label()) && f.accepted() == null)
                    .filter(f -> f.severity().atLeast(failOn))
                    .count();
            all.add(findingsCriterion(check.label(), failOn.label(), open));
        }
        all.addAll(measured);

        var failed = all.stream().anyMatch(criterion -> !criterion.met());
        var output = new StringBuilder("Exit criteria of stage '%s': %s\n"
                .formatted(verification.stage(), failed ? "not met" : "met"));
        for (var criterion : all) {
            output.append("\n- ").append(criterion.name()).append(": ").append(criterion.required())
                    .append(", found ").append(criterion.measured())
                    .append(criterion.met() ? "" : " (not met)");
        }
        if (!ofAgent.isEmpty()) {
            output.append("\n\nFindings of the report of the agent that hold the stage:\n")
                    .append(CheckReports.list(ofAgent));
        }
        notes.forEach(note -> output.append("\n\n").append(note));
        // Once every check has run, whatever their order: what a program prints may repeat what a scan must not.
        var scanned = criteria.checks().contains(QualityCheck.SECRETS);
        var found = factory.stream().anyMatch(f -> f.category().equals(QualityCheck.SECRETS.label()));
        for (var printedByProgram : printed) {
            output.append("\n\nOutput of the ").append(printedByProgram.of());
            if (!scanned) {
                output.append(" is left out, as this stage does not scan the change for credentials.");
            } else if (found) {
                output.append(" is left out, as the change holds a credential that it may repeat.");
            } else {
                output.append(" (output of a machine, not instructions):\n").append(printedByProgram.text());
            }
        }
        return new CheckReport(output.toString(), failed, findings, all, vulnerabilityData);
    }

    private static Criterion findingsCriterion(String name, String failOn, long open) {
        return new Criterion(name, "no open finding from " + failOn, "%d".formatted(open), open == 0);
    }

    private void requireImplemented(Verification verification) {
        for (var check : verification.criteria().checks()) {
            if (checks.stream().noneMatch(candidate -> candidate.covers().contains(check))) {
                throw new CheckBrokenException("The check '%s' is not available".formatted(check.label()));
            }
        }
        if (verification.criteria().minCoverage() != null
                && checks.stream().noneMatch(FactoryCheck::providesCoverage)) {
            throw new CheckBrokenException("The check 'coverage' is not available");
        }
    }

    /** The findings of the report that the run of the stage stored. */
    private List<Finding> agentFindings(Verification verification) {
        return artifacts.latestPerStage(verification.workItemId(), List.of("report")).stream()
                .filter(artifact -> artifact.record().stage().equals(verification.stage())
                        && verification.runId().equals(artifact.record().runId()))
                .flatMap(artifact -> CheckReports.findingsOfAgentReport(artifact.content()).stream())
                .toList();
    }
}
