package dev.asf.governance.core.application.decideautomaticmerge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.asf.governance.core.MergeDecision;
import dev.asf.governance.core.MergeReason;
import dev.asf.governance.core.PathRulesEngine;
import dev.asf.governance.core.Policies;
import dev.asf.governance.core.RiskAssessor;
import dev.asf.governance.core.application.FakeProjects;
import dev.asf.governance.core.application.InMemoryAssessments;
import dev.asf.governance.core.application.InMemoryPolicies;
import dev.asf.governance.core.application.InMemorySamples;
import dev.asf.governance.core.application.InMemorySwitches;
import dev.asf.governance.core.domain.model.AssessedFile;
import dev.asf.governance.core.domain.model.AutomaticMergeSwitch;
import dev.asf.governance.core.domain.model.Decision;
import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.domain.model.PolicyActivation;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.PatchReader;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.quality.api.FindingRecord;
import dev.asf.quality.api.Verdict;
import dev.asf.quality.api.VerificationRecord;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What governance reads for a merge without a person, each condition from where it is stored. */
class DecideAutomaticMergeQueryHandlerTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));
    private static final RunId RUN = new RunId(new UUID(0, 2));
    private static final String DIGEST = "digest";
    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");

    private final InMemorySwitches switches = new InMemorySwitches();
    private final InMemoryAssessments assessments = new InMemoryAssessments();
    private final InMemoryPolicies policies = new InMemoryPolicies();
    private final InMemorySamples samples = new InMemorySamples();
    private final FakeProjects projects = new FakeProjects();
    private final List<Gate> gates = new ArrayList<>();
    private List<VerificationRecord> verifications = List.of(verification(Verdict.PASSED));

    private DecideAutomaticMergeQueryHandlerTest() {
        var first = Policies.withRule(Policies.valid("1.0.0"), "code", 1, "**/*.java");
        var stricter = Policies.withRule(Policies.valid("1.1.0"), "code", 2, "**/*.java");
        policies.add(List.of(first, stricter), NOW);
        policies.add(PolicyActivation.initial(PolicyVersion.parse("1.0.0"), NOW));
        project(1, Map.of());
    }

    @Test
    void allowsWhatEveryConditionAllowsAndSaysWhatThatRestsOn() {
        assess(1, List.of());

        var decision = decide();

        assertEquals(List.of(), decision.reasons());
        assertEquals(1, decision.tier());
        assertEquals("1.0.0", decision.policyVersion());
    }

    @Test
    void aPolicyThatWasActivatedSinceRaisesTheTier() {
        assess(1, List.of());
        policies.add(policies.latestActivation()
                .orElseThrow()
                .followedBy(PolicyVersion.parse("1.1.0"), "guard", "Stricter", NOW));

        var decision = decide();

        // Tier 2 needs a code owner too, whom nobody asked when it was tier 1.
        assertEquals(List.of("TIER", "APPROVAL_MISSING"), codes(decision));
        assertEquals(2, decision.tier());
    }

    @Test
    void theStoredTierHoldsWhatAnAgentRaised() {
        assess(2, List.of("code-owner"));

        var decision = decide();

        assertEquals(List.of("TIER", "APPROVAL_MISSING"), codes(decision));
        assertEquals(2, decision.tier());
    }

    @Test
    void anApprovalThatTheProjectRequiresSinceMustBeForExactlyThisChange() {
        assess(1, List.of());
        project(1, Map.of("security", new RiskTier(1)));
        assertEquals(List.of("APPROVAL_MISSING"), codes(decide()));

        gates.add(gate("another digest", GateStatus.APPROVED));
        gates.add(gate(DIGEST, GateStatus.WITHDRAWN));
        assertEquals(List.of("APPROVAL_MISSING"), codes(decide()));

        gates.add(gate(DIGEST, GateStatus.APPROVED));
        assertEquals(List.of(), codes(decide()));
    }

    @Test
    void anOpenFindingOfMediumSeverityHoldsAndAnAcceptedOneDoesNot() {
        assess(1, List.of());
        verifications = List.of(verification(Verdict.PASSED, finding(Severity.LOW, null)));
        assertEquals(List.of(), codes(decide()));

        verifications = List.of(verification(
                Verdict.PASSED, finding(Severity.MEDIUM, null), finding(Severity.HIGH, "bob")));
        assertEquals(
                "1 finding of medium severity or higher is open", decide().reasons().getFirst().detail());

        verifications = List.of(verification(Verdict.PASSED, finding(Severity.HIGH, "bob")));
        assertEquals(List.of(), codes(decide()));
    }

    @Test
    void aVerificationThatDidNotPassOrIsMissingHolds() {
        assess(1, List.of());
        for (var records : List.of(
                List.<VerificationRecord>of(), List.of(verification(Verdict.FAILED)),
                List.of(verification(Verdict.BROKEN)))) {
            verifications = records;
            assertEquals(List.of("NOT_VERIFIED"), codes(decide()));
        }
    }

    @Test
    void aChangeWithoutAnAssessmentOfItsRunIsHeld() {
        assertEquals(List.of("NOT_ASSESSED"), codes(decide()));
    }

    @Test
    void theStopAndWaitingReviewsHold() {
        assess(1, List.of());
        switches.add(AutomaticMergeSwitch.stop(1, "olga", NOW));
        for (int i = 0; i < 2; i++) {
            samples.insertIfAbsent(MergeSample.draw(
                    new WorkItemId(new UUID(1, i)), "shop", "ann", "c", NOW, true));
        }

        assertEquals(List.of("STOPPED", "REVIEWS_WAITING"), codes(decide()));
    }

    @Test
    void aProjectWithoutTheSettingHolds() {
        assess(1, List.of());
        projects.add("shop", null, null, null, Map.of());

        assertEquals(List.of("NOT_ALLOWED"), codes(decide()));
    }

    @Test
    void aSwitchThatCannotBeReadDecidesNothing() {
        assess(1, List.of());
        switches.unreadable = true;

        assertThrows(IllegalStateException.class, this::decide);
    }

    private void project(int highestTier, Map<String, RiskTier> approvals) {
        projects.projects.put("shop", new ProjectView(
                "shop", "Shop", null, new WorkflowRef("simple", "2.0.0"), null, null, approvals, null,
                new ProjectView.AutomaticMerge(highestTier, 100)));
    }

    private void assess(int tier, List<String> required) {
        var files = PatchReader.read(Patch.of(
                        "diff --git a/App.java b/App.java\nnew file mode 100644\nindex 0000000..e69de29\n".getBytes()))
                .orElseThrow()
                .stream()
                .map(AssessedFile::of)
                .toList();
        assessments.insertIfAbsent(new RiskAssessment(
                RUN, ID, new Risk(new RiskTier(tier), List.of(), files), PolicyVersion.parse("1.0.0"), null,
                required, NOW));
    }

    private static Gate gate(String digest, GateStatus status) {
        return Gate.createExisting(
                UUID.randomUUID(), ID, "security", RUN, "ann", new RiskTier(1), List.of("security"),
                GateSubject.CHANGE, digest, new Evidence(new RiskTier(1), List.of(), List.of()), NOW, status,
                List.of(new Decision("security", "bob", true, null, digest, NOW)));
    }

    private static VerificationRecord verification(Verdict verdict, FindingRecord... findings) {
        return new VerificationRecord("test", verdict, List.of(findings));
    }

    private static FindingRecord finding(Severity severity, String acceptedBy) {
        return new FindingRecord(severity, "code", "App.java", 1, "A problem", acceptedBy, null);
    }

    private static List<String> codes(MergeDecision decision) {
        return decision.reasons().stream().map(MergeReason::code).toList();
    }

    private MergeDecision decide() {
        var workItems = (WorkItemApi) Proxy.newProxyInstance(
                WorkItemApi.class.getClassLoader(), new Class<?>[] {WorkItemApi.class},
                (_, _, _) -> Optional.of(new WorkItemView(
                        ID, "demo", "shop", "Do it", WorkItemStatus.IN_REVIEW, "test", null, List.of(), 0,
                        new WorkflowRef("simple", "2.0.0"), "ann", false)));
        var gateRepository = (GateRepository) Proxy.newProxyInstance(
                GateRepository.class.getClassLoader(), new Class<?>[] {GateRepository.class}, (_, _, _) -> gates);
        var workflows = new Workflows() {
            @Override
            public CompiledWorkflow current() {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<CompiledWorkflow> current(dev.asf.projectworkflow.api.WorkKind kind) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<CompiledWorkflow> find(WorkflowRef ref) {
                return Optional.of(new CompiledWorkflow("simple", "2.0.0", List.of(
                        new CompiledWorkflow.Stage("implement", "coder"),
                        new CompiledWorkflow.Stage(
                                "test", "tester", new CompiledWorkflow.Rework("implement", 1), null,
                                new CompiledWorkflow.Exit(Set.of(), Severity.HIGH, null)))));
            }

            @Override
            public List<String> automaticMerge(WorkflowRef ref, int tier) {
                return List.of();
            }
        };
        var response = new DecideAutomaticMergeQueryHandler(
                        switches, assessments, policies, new RiskAssessor(new PathRulesEngine()), gateRepository,
                        samples, workItems, projects, workflows, _ -> verifications, 2)
                .handle(new DecideAutomaticMergeQuery(ID, RUN, DIGEST));
        return response.getResponse();
    }
}
