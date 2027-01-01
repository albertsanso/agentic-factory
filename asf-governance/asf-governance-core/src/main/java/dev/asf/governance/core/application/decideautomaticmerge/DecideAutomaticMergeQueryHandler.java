package dev.asf.governance.core.application.decideautomaticmerge;

import dev.asf.governance.core.MergeDecision;
import dev.asf.governance.core.AutomaticMergeRule;
import dev.asf.governance.core.RiskAssessor;
import dev.asf.governance.core.domain.model.AutomaticMergeSwitch;
import dev.asf.governance.core.domain.model.Decision;
import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.AutomaticMergeSwitchRepository;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import dev.asf.governance.core.domain.port.PolicyRepository;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.Severity;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.quality.api.Verdict;
import dev.asf.quality.api.VerificationRecord;
import dev.asf.quality.api.VerificationRecords;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemView;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Reads every fact anew, the switch first, and leaves the judgement to {@link AutomaticMergeRule}. */
public class DecideAutomaticMergeQueryHandler
        extends DomainQueryHandler<DecideAutomaticMergeQuery, MergeDecision> {

    private final AutomaticMergeSwitchRepository switches;
    private final RiskAssessmentRepository assessments;
    private final PolicyRepository policies;
    private final RiskAssessor assessor;
    private final GateRepository gates;
    private final MergeSampleRepository samples;
    private final WorkItemApi workItems;
    private final Projects projects;
    private final Workflows workflows;
    private final VerificationRecords verifications;
    private final int mostWaiting;

    public DecideAutomaticMergeQueryHandler(
            AutomaticMergeSwitchRepository switches,
            RiskAssessmentRepository assessments,
            PolicyRepository policies,
            RiskAssessor assessor,
            GateRepository gates,
            MergeSampleRepository samples,
            WorkItemApi workItems,
            Projects projects,
            Workflows workflows,
            VerificationRecords verifications,
            int mostWaiting) {
        this.switches = switches;
        this.assessments = assessments;
        this.policies = policies;
        this.assessor = assessor;
        this.gates = gates;
        this.samples = samples;
        this.workItems = workItems;
        this.projects = projects;
        this.workflows = workflows;
        this.verifications = verifications;
        this.mostWaiting = mostWaiting;
    }

    @Override
    public DomainQueryResponse<MergeDecision> handle(DecideAutomaticMergeQuery query) {
        var workItem = workItems.find(query.workItemId())
                .orElseThrow(() -> new IllegalStateException("There is no work item " + query.workItemId()));
        var project = projects.find(workItem.project())
                .orElseThrow(() -> new IllegalStateException("There is no project " + workItem.project()));
        var policy = policies.active()
                .orElseThrow(() -> new IllegalStateException("No policy version is active"))
                .policy();
        // The assessment of the delivered run alone; another one is not about what would merge.
        var assessed = assessments.find(query.runId())
                .filter(assessment -> assessment.workItemId().equals(query.workItemId()))
                .filter(assessment -> project.riskClass() == null
                        || policy.riskClass(project.riskClass()).isPresent());
        var tier = assessed.map(assessment -> tier(policy, project, assessment)).orElse(null);
        var allowed = Optional.ofNullable(project.automaticMerge())
                .map(merging -> new RiskTier(merging.highestTier()))
                .orElse(null);

        var records = verifications.latest(query.workItemId());
        var waiting = samples.countWaiting(workItem.project());
        // The switch last among what is read here, as close to the merge as can be.
        var stopped = switches.latest().filter(AutomaticMergeSwitch::stopped).isPresent();
        var facts = new AutomaticMergeRule.Facts(
                stopped,
                allowed,
                tier,
                assessed.map(assessment -> required(policy, project, assessment, tier)).orElse(Set.of()),
                approved(query),
                unverified(workItem, records),
                (int) records.stream()
                        .flatMap(record -> record.findings().stream())
                        .filter(finding -> finding.acceptedBy() == null
                                && finding.severity().atLeast(Severity.MEDIUM))
                        .count(),
                workflows.automaticMerge(
                        workItem.workflow(), tier == null || tier.level() == 0 ? 0 : 1),
                waiting,
                mostWaiting);
        return DomainQueryResponse.sucessResponse(new MergeDecision(
                AutomaticMergeRule.reasons(facts),
                tier == null ? null : tier.level(),
                policy.version().toString()));
    }

    /** The stored one holds what an agent raised, which the active policy does not know; the policy may be stricter. */
    private RiskTier tier(Policy policy, ProjectView project, RiskAssessment assessment) {
        var now = assessor.replay(policy, project.riskClass(), assessment.risk()).tier();
        return now.compareTo(assessment.tier()) > 0 ? now : assessment.tier();
    }

    private Set<String> required(Policy policy, ProjectView project, RiskAssessment assessment, RiskTier tier) {
        var required = new LinkedHashSet<>(assessment.requiredRoles());
        required.addAll(policy.rolesAt(tier, project.riskClass()));
        project.approvals().forEach((role, from) -> {
            if (tier.atLeast(from)) {
                required.add(role);
            }
        });
        return required;
    }

    /** The roles that approved exactly this change, at gates that passed. */
    private Set<String> approved(DecideAutomaticMergeQuery query) {
        var approved = new HashSet<String>();
        gates.findByWorkItem(query.workItemId()).stream()
                .filter(gate -> gate.subject() == GateSubject.CHANGE && gate.status() == GateStatus.APPROVED)
                .filter(gate -> gate.changeDigest().equals(query.changeDigest()))
                .flatMap(gate -> gate.decisions().stream())
                .filter(Decision::approved)
                .forEach(decision -> approved.add(decision.role()));
        return approved;
    }

    /** The stages that have exit criteria and did not pass them, and any other verification that did not pass. */
    private List<String> unverified(WorkItemView workItem, List<VerificationRecord> records) {
        var passed = records.stream()
                .filter(record -> record.verdict() == Verdict.PASSED)
                .map(VerificationRecord::stage)
                .collect(Collectors.toSet());
        var unverified = new LinkedHashSet<String>();
        workflows.find(workItem.workflow())
                .map(CompiledWorkflow::stages)
                .orElse(List.of())
                .stream()
                .filter(stage -> stage.exit() != null && !passed.contains(stage.id()))
                .forEach(stage -> unverified.add(stage.id()));
        records.stream()
                .filter(record -> record.verdict() != Verdict.PASSED)
                .forEach(record -> unverified.add(record.stage()));
        return List.copyOf(unverified);
    }
}
