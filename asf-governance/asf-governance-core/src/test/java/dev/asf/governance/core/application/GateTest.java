package dev.asf.governance.core.application;

import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.core.GateDetails;
import dev.asf.governance.core.GateOutline;
import dev.asf.governance.core.application.checkgateaccess.CheckGateAccessQuery;
import dev.asf.governance.core.application.checkgateaccess.CheckGateAccessQueryHandler;
import dev.asf.governance.core.application.findgatedeciders.FindGateDecidersQuery;
import dev.asf.governance.core.application.findgatedeciders.FindGateDecidersQueryHandler;
import dev.asf.governance.core.application.findgateoutline.FindGateOutlineQuery;
import dev.asf.governance.core.application.findgateoutline.FindGateOutlineQueryHandler;
import dev.asf.governance.core.GateReader;
import dev.asf.governance.core.GateRejection;
import dev.asf.governance.core.application.approvegate.ApproveGateCommand;
import dev.asf.governance.core.application.approvegate.ApproveGateCommandHandler;
import dev.asf.governance.core.application.finddecidablegates.FindDecidableGatesQuery;
import dev.asf.governance.core.application.finddecidablegates.FindDecidableGatesQueryHandler;
import dev.asf.governance.core.application.findgate.FindGateQuery;
import dev.asf.governance.core.application.findgate.FindGateQueryHandler;
import dev.asf.governance.core.application.findworkitemgates.FindWorkItemGatesQuery;
import dev.asf.governance.core.application.findworkitemgates.FindWorkItemGatesQueryHandler;
import dev.asf.governance.core.application.opengate.OpenGateCommand;
import dev.asf.governance.core.application.opengate.OpenGateCommandHandler;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.governance.core.application.requestgatechanges.RequestGateChangesCommand;
import dev.asf.governance.core.application.requestgatechanges.RequestGateChangesCommandHandler;
import dev.asf.governance.core.application.withdrawgates.WithdrawGatesCommand;
import dev.asf.governance.core.application.withdrawgates.WithdrawGatesCommandHandler;
import dev.asf.governance.core.domain.event.GateDecidedEvent;
import dev.asf.governance.core.domain.model.AssessedFile;
import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.SpecificationVersion;
import dev.asf.governance.core.application.findworkitemspecifications.FindWorkItemSpecificationsQuery;
import dev.asf.governance.core.application.findworkitemspecifications.FindWorkItemSpecificationsQueryHandler;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.model.RiskReason;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.Severity;
import dev.asf.quality.api.FindingRecord;
import dev.asf.quality.api.Verdict;
import dev.asf.quality.api.VerificationRecord;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every scenario of the decisions of the spec {@code human-gates}, without storage. */
class GateTest {

    private List<VerificationRecord> verifications = List.of();

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(1, 1));
    private static final RunId RUN = new RunId(new UUID(2, 1));
    private static final CodeChange CHANGE = new CodeChange("0123abc", Patch.of("diff".getBytes()));

    private final Gates gates = new Gates();
    /** Whether the workflow of the work item asks for signatures at the gate of the stage. */
    private boolean signed;
    private final Map<String, Set<String>> roles = new LinkedHashMap<>(Map.of(
            "alice", Set.of("code-owner"),
            "bob", Set.of("security"),
            "carol", Set.of("code-owner", "security"),
            "requester", Set.of("code-owner", "security")));
    private final Clock clock = Clock.fixed(Instant.parse("2026-01-02T03:04:05Z"), ZoneOffset.UTC);
    private final InMemoryAssessments assessments = new InMemoryAssessments();
    private PolicyVersion policyVersion = PolicyVersion.parse("1.2.0");
    private Risk risk = new Risk(new RiskTier(2), List.of(), List.of());
    private List<StageOutput> reports = List.of(
            new StageOutput("implement", "coder", "done", false), new StageOutput("test", "tester", "green", false));

    @Test
    void passesWhenEveryRoleHasApprovedEachThroughAnotherPerson() {
        var id = open("code-owner", "security");

        assertEquals(Optional.empty(), approve(id, "alice", "code-owner"));
        assertEquals(GateStatus.OPEN, gates.gate(id).status());
        assertEquals(List.of("security"), find(id).missingRoles());
        assertTrue(gates.decided.isEmpty());
        assertEquals(Optional.empty(), approve(id, "bob", "security"));

        assertEquals(GateStatus.APPROVED, gates.gate(id).status());
        var event = gates.decided.getFirst();
        assertEquals(1, gates.decided.size());
        assertTrue(event.approved());
        assertEquals(RUN, event.runId());
        assertEquals("bob", event.approver());
        var decision = find(id).decisions().getFirst();
        assertEquals("alice", decision.approver());
        assertEquals("code-owner", decision.role());
        assertEquals(CHANGE.digest(), decision.changeDigest());
        assertEquals(clock.instant(), decision.decidedAt());
    }

    @Test
    void aGateThatNeedsSignaturesTakesNoOtherApprovalForAnyRole() {
        signed = true;
        // The role security is one that only the policy adds.
        var id = open("code-owner", "security");

        assertEquals(Optional.of(GateRejection.SIGNATURE_REQUIRED), approve(id, "alice", "code-owner"));
        assertEquals(Optional.of(GateRejection.SIGNATURE_REQUIRED), approve(id, "bob", "security"));
        assertTrue(gates.gate(id).decisions().isEmpty());
        assertEquals(Optional.empty(), sign(id, "alice", "code-owner", CHANGE.digest()));
        assertEquals(Optional.empty(), sign(id, "bob", "security", CHANGE.digest()));

        assertEquals(GateStatus.APPROVED, gates.gate(id).status());
        assertEquals(true, gates.decided.getFirst().signed());
        var decision = find(id).decisions().getFirst();
        assertEquals("alice", decision.approver());
        assertEquals("I approve this change as code-owner", decision.meaning());
        assertEquals(CHANGE.digest(), decision.changeDigest());
        assertEquals(clock.instant(), decision.decidedAt());
    }

    @Test
    void changesAreRequestedWithoutASignature() {
        signed = true;
        var id = open("code-owner");

        assertEquals(Optional.empty(), requestChanges(id, "alice", "code-owner", "not yet"));

        assertEquals(GateStatus.CHANGES_REQUESTED, gates.gate(id).status());
        assertEquals(null, gates.decided.getFirst().signed());
    }

    @Test
    void aGateWithoutSignaturesRecordsNoneEvenIfOneWasGiven() {
        var id = open("code-owner");

        assertEquals(Optional.empty(), sign(id, "alice", "code-owner", CHANGE.digest()));

        assertEquals(null, find(id).decisions().getFirst().meaning());
        assertEquals(false, gates.decided.getFirst().signed());
    }

    @Test
    void refusesTheSecondRoleOfOnePerson() {
        var id = open("code-owner", "security");
        approve(id, "carol", "code-owner");

        assertEquals(Optional.of(GateRejection.ALREADY_APPROVED), approve(id, "carol", "security"));
        assertEquals(
                Optional.of(GateRejection.ALREADY_APPROVED), requestChanges(id, "carol", "security", "no"));
        assertEquals(GateStatus.OPEN, gates.gate(id).status());
    }

    @Test
    void refusesTheRequesterAlsoWithTheApproverRole() {
        var id = open("code-owner");

        assertEquals(Optional.of(GateRejection.REQUESTER), approve(id, "requester", "code-owner"));
        assertEquals(Optional.of(GateRejection.REQUESTER), requestChanges(id, "requester", "code-owner", "x"));
        assertTrue(gates.gate(id).decisions().isEmpty());
    }

    @Test
    void refusesWhoAuthoredOrCommittedACommitOfTheChange() {
        authors = List.of("alice-gh", "Carol Unlinked");
        var id = open("code-owner");

        assertEquals(Optional.of(GateRejection.OWN_COMMIT), approve(id, "alice", "code-owner"));
        assertEquals(Optional.of(GateRejection.OWN_COMMIT), requestChanges(id, "alice", "code-owner", "no"));
        assertTrue(gates.gate(id).decisions().isEmpty());
        assertEquals(GateStatus.OPEN, gates.gate(id).status());
    }

    @Test
    void theLoginIsComparedWithoutRegardToCase() {
        authors = List.of("Alice-GH");
        var id = open("code-owner");

        assertEquals(Optional.of(GateRejection.OWN_COMMIT), approve(id, "alice", "code-owner"));
    }

    @Test
    void anotherApproverMayDecideAboutAChangeWithCommitsOfPeople() {
        authors = List.of("alice-gh");
        var id = open("code-owner", "security");

        assertEquals(Optional.of(GateRejection.UNKNOWN_LOGIN), approve(id, "carol", "code-owner"));
        assertEquals(Optional.empty(), approve(id, "bob", "security"));
    }

    @Test
    void refusesAnApproverWhoseLoginIsUnknownWhenPeopleCommitted() {
        authors = List.of("alice-gh");
        var id = open("code-owner");

        // carol has the role but no login on the platform.
        assertEquals(Optional.of(GateRejection.UNKNOWN_LOGIN), approve(id, "carol", "code-owner"));
        assertEquals(Optional.of(GateRejection.UNKNOWN_LOGIN), requestChanges(id, "carol", "code-owner", "no"));
        assertEquals(GateStatus.OPEN, gates.gate(id).status());
    }

    @Test
    void acceptsAnApproverWithoutALoginWhenOnlyAgentsCommitted() {
        authors = List.of();
        var id = open("code-owner");

        assertEquals(Optional.empty(), approve(id, "carol", "code-owner"));
        assertEquals(GateStatus.APPROVED, gates.gate(id).status());
    }

    @Test
    void showsTheAuthorsOnTheGateAndOnTheGatesOfTheWorkItem() {
        authors = List.of("alice-gh", "Carol Unlinked");
        var id = open("code-owner");

        assertEquals(List.of("alice-gh", "Carol Unlinked"), find(id).authors());
        var response = new FindWorkItemGatesQueryHandler(gates, workItems(), reader())
                .handle(new FindWorkItemGatesQuery(WORK_ITEM, "anybody"));
        @SuppressWarnings("unchecked")
        var shown = (List<GateDetails>) response.getResponse();
        assertEquals(List.of("alice-gh", "Carol Unlinked"), shown.getFirst().authors());
    }

    @Test
    void refusesSomebodyWithoutTheApproverRole() {
        var id = open("code-owner");

        assertEquals(Optional.of(GateRejection.NOT_AN_APPROVER), approve(id, "bob", "code-owner"));
        assertEquals(Optional.of(GateRejection.NOT_AN_APPROVER), requestChanges(id, "operator", "code-owner", "x"));
        assertEquals(GateStatus.OPEN, gates.gate(id).status());
    }

    @Test
    void refusesARoleThatTheGateDoesNotWaitFor() {
        var id = open("code-owner", "security");
        approve(id, "alice", "code-owner");

        assertEquals(Optional.of(GateRejection.ROLE_NOT_MISSING), approve(id, "carol", "code-owner"));
    }

    @Test
    void refusesADecisionAboutAnotherChange() {
        var id = open("code-owner");

        var refused = approve(id, "alice", "code-owner", new CodeChange("0123abc", Patch.of("other".getBytes())).digest());

        assertEquals(Optional.of(GateRejection.OTHER_CHANGE), refused);
        assertEquals(GateStatus.OPEN, gates.gate(id).status());
    }

    @Test
    void closesWithTheFirstRequestForChangesAlsoAfterAnApproval() {
        var id = open("code-owner", "security");
        approve(id, "alice", "code-owner");

        assertEquals(Optional.empty(), requestChanges(id, "bob", "security", "Check the token"));

        assertEquals(GateStatus.CHANGES_REQUESTED, gates.gate(id).status());
        var event = gates.decided.getFirst();
        assertEquals("Check the token", event.comment());
        assertTrue(!event.approved());
        assertEquals(Optional.of(GateRejection.CLOSED), approve(id, "carol", "security"));
        assertEquals(1, gates.decided.size());
    }

    @Test
    void refusesARequestForChangesWithoutAComment() {
        var id = open("code-owner");

        assertEquals(Optional.of(GateRejection.NO_COMMENT), requestChanges(id, "alice", "code-owner", " "));
        assertEquals(GateStatus.OPEN, gates.gate(id).status());
    }

    @Test
    void refusesADecisionAboutAnUnknownGate() {
        assertEquals(Optional.of(GateRejection.NOT_FOUND), approve(UUID.randomUUID(), "alice", "code-owner"));
    }

    @Test
    void opensOneGateHoweverOftenItIsAsked() {
        var id = open("code-owner");
        var first = gates.gate(id);

        openWithId(id, "code-owner");

        assertEquals(List.of(first), List.copyOf(gates.stored.values()));
    }

    @Test
    void theApprovalsOfAnEarlierGateDoNotCountForANewOne() {
        var first = open("code-owner", "security");
        approve(first, "alice", "code-owner");
        requestChanges(first, "bob", "security", "again");

        var second = open("code-owner", "security");

        assertEquals(List.of("code-owner", "security"), find(second).missingRoles());
    }

    @Test
    void aWithdrawnGateCannotBeDecidedAndADecidedOneStaysDecided() {
        var decided = open("code-owner");
        approve(decided, "alice", "code-owner");
        var open = open("code-owner");

        new WithdrawGatesCommandHandler(gates).handle(new WithdrawGatesCommand(WORK_ITEM));

        assertEquals(GateStatus.APPROVED, gates.gate(decided).status());
        assertEquals(GateStatus.WITHDRAWN, gates.gate(open).status());
        assertEquals(Optional.of(GateRejection.CLOSED), approve(open, "carol", "code-owner"));
        assertTrue(decidable("alice").isEmpty());
    }

    @Test
    void keepsTheRecordOfAnApproverWhoIsRemoved() {
        var id = open("code-owner");
        approve(id, "alice", "code-owner");

        roles.remove("alice");

        assertEquals("alice", find(id).decisions().getFirst().approver());
    }

    @Test
    void showsTheReportsAndTheTierAsPassed() {
        var id = open("code-owner");

        assertEquals(
                List.of(
                        new Evidence.Item(Evidence.Check.TIER, Evidence.Mark.PASSED, null, null, null),
                        new Evidence.Item(Evidence.Check.REPORT, Evidence.Mark.PASSED, "implement", "coder", "done"),
                        new Evidence.Item(Evidence.Check.REPORT, Evidence.Mark.PASSED, "test", "tester", "green")),
                find(id).evidence().items());
    }

    @Test
    void namesThePolicyVersionOfItsAssessmentUnlessThatIsNotKnown() {
        assertEquals("1.2.0", find(open("code-owner")).policyVersion().toString());
    }

    @Test
    void aGateFromBeforePoliciesHadVersionsNamesNone() {
        policyVersion = null;

        assertEquals(null, find(open("code-owner")).policyVersion());
    }

    @Test
    void namesEveryOpenPointAsNeedingAttention() {
        risk = new Risk(
                RiskTier.HIGHEST,
                List.of(new RiskReason(RiskReason.AGENT, RiskTier.HIGHEST, List.of(), "touches logins")),
                List.of(
                        new AssessedFile("gone.txt", true, false, true, 0, 3),
                        new AssessedFile("logo.png", false, true, true, 0, 0),
                        new AssessedFile("kept.txt", false, false, true, 1, 0)));
        reports = List.of(new StageOutput("test", "tester", "it breaks", true));

        var evidence = find(open("code-owner")).evidence();

        assertEquals(RiskTier.HIGHEST, evidence.tier());
        assertEquals(1, evidence.reasons().size());
        assertEquals(
                List.of(
                        "TIER null null",
                        "AGENT_RAISED_TIER null touches logins",
                        "DELETED_FILE gone.txt null",
                        "BINARY_FILE logo.png null",
                        "REPORT test it breaks"),
                evidence.items().stream()
                        .filter(item -> item.mark() == Evidence.Mark.ATTENTION)
                        .map(item -> item.check() + " " + item.subject() + " " + item.detail())
                        .toList());
        assertEquals(5, evidence.items().size());
    }

    @Test
    void anotherApproverOfTheProjectDecidesAnOpenGateAndTheFormerOneCannot() {
        var gate = open("code-owner", "security");
        assertEquals(Optional.empty(), approve(gate, "alice", "code-owner"));
        roles.put("alice", Set.of());
        roles.put("bob", Set.of());
        roles.put("dave", Set.of("security"));

        assertEquals(Optional.of(GateRejection.NOT_AN_APPROVER), approve(gate, "bob", "security"));
        assertEquals(Optional.empty(), approve(gate, "dave", "security"));

        // The approval of somebody who was replaced afterwards still counts.
        assertEquals(GateStatus.APPROVED, gates.find(gate).orElseThrow().status());
    }

    @Test
    void listsNothingOfAProjectThatTheCallerHasNoAccessTo() {
        open("code-owner");
        assertEquals(1, decidable("alice").size());

        access = new ProjectAccess(false, Set.of("other"));

        assertTrue(decidable("alice").isEmpty());
    }

    @Test
    void listsOnlyWhatTheCallerCanDecideNow() {
        var both = open("code-owner", "security");
        var security = open("security");

        assertEquals(List.of(both), decidable("alice"));
        assertEquals(List.of(both, security), decidable("bob"));
        assertTrue(decidable("requester").isEmpty());
        assertTrue(decidable("operator").isEmpty());
        approve(both, "carol", "code-owner");
        assertEquals(List.of(security), decidable("carol"));
        assertTrue(decidable("alice").isEmpty());
        assertEquals(List.of(both, security), decidable("bob"));
    }

    @Test
    void showsAllGatesOfAWorkItemNewestFirstToAnybody() {
        var first = open("code-owner");
        var second = open("security");

        var response = new FindWorkItemGatesQueryHandler(gates, workItems(), reader())
                .handle(new FindWorkItemGatesQuery(WORK_ITEM, "anybody"));

        @SuppressWarnings("unchecked")
        var shown = (List<GateDetails>) response.getResponse();
        assertEquals(List.of(second, first), shown.stream().map(GateDetails::id).toList());
        assertEquals("demo", shown.getFirst().repository());
        assertEquals("Do it", shown.getFirst().description());
    }

    /** Whatever keeps a person from deciding, the list, the gate itself and the decision say the same. */
    @Test
    void theListTheGateAndTheDecisionAgreeForEveryRejection() {
        roles.put("dave", Set.of("code-owner"));
        logins.put("dave", "dave-gh");
        authors = List.of("alice-gh");
        var id = open("code-owner", "security");
        agreeOn(id, "requester", "code-owner", GateRejection.REQUESTER);
        agreeOn(id, "auditor", "code-owner", GateRejection.NOT_AN_APPROVER);
        agreeOn(id, "alice", "code-owner", GateRejection.OWN_COMMIT);
        agreeOn(id, "carol", "code-owner", GateRejection.UNKNOWN_LOGIN);
        assertEquals(Set.of("security"), find(id, "bob").decidable().roles());
        assertEquals(List.of(id), decidable("bob"));

        authors = List.of();
        assertEquals(Set.of("code-owner", "security"), find(id, "carol").decidable().roles());
        assertEquals(Optional.empty(), approve(id, "alice", "code-owner"));
        agreeOn(id, "alice", "code-owner", GateRejection.ALREADY_APPROVED);
        agreeOn(id, "dave", "code-owner", GateRejection.ROLE_NOT_MISSING);
        assertEquals(Set.of("security"), find(id, "carol").decidable().roles());

        assertEquals(Optional.empty(), approve(id, "bob", "security"));
        agreeOn(id, "carol", "security", GateRejection.CLOSED);
    }

    private void agreeOn(UUID id, String user, String role, GateRejection rejection) {
        assertEquals(Optional.of(rejection), approve(id, user, role), user);
        assertEquals(Optional.of(rejection), requestChanges(id, user, role, "no"), user);
        assertEquals(rejection, find(id, user).decidable().rejection(), user);
        assertTrue(find(id, user).decidable().roles().isEmpty(), user);
        assertTrue(decidable(user).isEmpty(), user);
    }

    @Test
    void theDecidersOfAGateAreThoseWhoseListHoldsIt() {
        authors = List.of("alice-gh");
        var id = open("code-owner", "security");
        var users = List.of("requester", "alice", "bob", "carol", "operator");

        // Requester, author of a commit, unknown login and missing role are left out.
        assertEquals(Map.of("bob", Set.of("security")), deciders(id, users));

        authors = List.of();
        assertEquals(
                Map.of("alice", Set.of("code-owner"), "bob", Set.of("security"), "carol", Set.of("code-owner", "security")),
                deciders(id, users));
        users.forEach(user -> assertEquals(decidable(user).contains(id), deciders(id, users).containsKey(user), user));

        access = new ProjectAccess(false, Set.of());
        assertEquals(Map.of(), deciders(id, users));
        access = ProjectAccess.EVERY;

        approve(id, "alice", "code-owner");
        approve(id, "bob", "security");
        assertEquals(Map.of(), deciders(id, users));
        assertEquals(Map.of(), deciders(UUID.randomUUID(), users));
    }

    @Test
    void nobodyHasAccessToAGateOfAnotherProjectOrToOneThatDoesNotExist() {
        var id = open("code-owner");

        assertTrue(mayAccess(id, "alice"));
        assertFalse(mayAccess(UUID.randomUUID(), "alice"));
        access = new ProjectAccess(false, Set.of("another"));
        assertFalse(mayAccess(id, "alice"));
    }

    @Test
    void theOutlineOfAGateHasNoCommentsToHide() {
        var id = open("code-owner", "security");
        approve(id, "alice", "code-owner");

        var outline = (GateOutline) new FindGateOutlineQueryHandler(gates)
                .handle(new FindGateOutlineQuery(id))
                .getResponse();

        assertEquals(WORK_ITEM, outline.workItemId());
        assertEquals(CHANGE.digest(), outline.changeDigest());
        assertEquals(GateStatus.OPEN, outline.status());
        assertEquals("alice", outline.decisions().getFirst().approver());
        assertEquals(0, outline.attention());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Set<String>> deciders(UUID id, List<String> users) {
        return (Map<String, Set<String>>) (Map<String, ?>) new FindGateDecidersQueryHandler(gates, reader(), projects())
                .handle(new FindGateDecidersQuery(id, users))
                .getResponse();
    }

    private boolean mayAccess(UUID id, String user) {
        return (Boolean) new CheckGateAccessQueryHandler(gates, workItems(), projects())
                .handle(new CheckGateAccessQuery(id, user))
                .getResponse();
    }

    private UUID open(String... required) {
        var id = UUID.randomUUID();
        openWithId(id, required);
        return id;
    }

    private void openWithId(UUID id, String... required) {
        assessments.insertIfAbsent(new RiskAssessment(
                RUN, WORK_ITEM, risk, policyVersion, null, List.of("code-owner"), clock.instant()));
        StageResults results = new StageResults() {
            @Override
            public Results of(WorkItemId workItem) {
                return new Results(Optional.of(CHANGE), reports, Optional.empty());
            }

            @Override
            public List<Specification> specifications(WorkItemId workItem) {
                return specifications;
            }
        };
        new OpenGateCommandHandler(gates, assessments, results, workItems(), _ -> verifications, workflows(), clock)
                .handle(new OpenGateCommand(id, WORK_ITEM, "test", RUN, List.of(required)));
    }

    private Workflows workflows() {
        var stage = new CompiledWorkflow.Stage(
                "test", "tester", null,
                new CompiledWorkflow.Gate("test", Map.of("code-owner", new RiskTier(0)), signed));
        var workflow = new CompiledWorkflow("simple", "2.0.0", List.of(stage));
        return (Workflows) java.lang.reflect.Proxy.newProxyInstance(
                Workflows.class.getClassLoader(), new Class<?>[] {Workflows.class}, (_, method, _) -> {
                    if (method.getName().equals("find")) {
                        return Optional.of(workflow);
                    }
                    throw new AssertionError(method.getName());
                });
    }

    private Optional<GateRejection> sign(UUID id, String user, String role, String change) {
        return rejection(new ApproveGateCommandHandler(gates, approvers(), delivery(), clock)
                .handle(new ApproveGateCommand(id, user, role, change, true)));
    }

    private Optional<GateRejection> approve(UUID id, String user, String role) {
        return approve(id, user, role, CHANGE.digest());
    }

    private Optional<GateRejection> approve(UUID id, String user, String role, String change) {
        return rejection(new ApproveGateCommandHandler(gates, approvers(), delivery(), clock)
                .handle(new ApproveGateCommand(id, user, role, change)));
    }

    private Optional<GateRejection> requestChanges(UUID id, String user, String role, String comment) {
        return rejection(new RequestGateChangesCommandHandler(gates, approvers(), delivery(), clock)
                .handle(new RequestGateChangesCommand(id, user, role, CHANGE.digest(), comment)));
    }

    private Set<String> rolesOf(String user) {
        return roles.getOrDefault(user, Set.of());
    }

    /** The people who wrote commits to the change, and the logins of the users on the platform. */
    private List<String> authors = List.of();
    private final Map<String, String> logins = new LinkedHashMap<>(Map.of("alice", "alice-gh", "bob", "bob-gh"));

    private Approvers approvers() {
        return new Approvers() {
            @Override
            public Set<String> rolesOf(String user) {
                throw new AssertionError("What counts at a gate depends on the project of its work item");
            }

            @Override
            public Set<String> rolesOf(String user, WorkItemId workItem) {
                assertEquals(WORK_ITEM, workItem);
                return GateTest.this.rolesOf(user);
            }

            @Override
            public String loginOf(String user) {
                return logins.get(user);
            }
        };
    }

    private ProjectAccess access = ProjectAccess.EVERY;

    private Projects projects() {
        return (Projects) java.lang.reflect.Proxy.newProxyInstance(
                Projects.class.getClassLoader(), new Class<?>[] {Projects.class}, (_, method, _) -> {
                    if (method.getName().equals("accessOf")) {
                        return access;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private ChangeDeliveryApi delivery() {
        return (ChangeDeliveryApi) java.lang.reflect.Proxy.newProxyInstance(
                ChangeDeliveryApi.class.getClassLoader(),
                new Class<?>[] {ChangeDeliveryApi.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("authors")) {
                        return authors;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static Optional<GateRejection> rejection(DomainCommandResponse response) {
        return response.isSuccess() ? Optional.empty() : Optional.of((GateRejection) response.getResponse());
    }

    private GateReader reader() {
        return new GateReader(approvers(), workItems(), delivery(), assessments);
    }

    private GateDetails find(UUID id) {
        return find(id, "anybody");
    }

    private GateDetails find(UUID id, String user) {
        return (GateDetails) new FindGateQueryHandler(gates, reader())
                .handle(new FindGateQuery(id, user))
                .getResponse();
    }

    @SuppressWarnings("unchecked")
    private List<UUID> decidable(String user) {
        var response = new FindDecidableGatesQueryHandler(gates, reader(), projects())
                .handle(new FindDecidableGatesQuery(user));
        return ((List<GateDetails>) response.getResponse()).stream().map(GateDetails::id).toList();
    }

    private static WorkItemApi workItems() {
        var view = new WorkItemView(
                WORK_ITEM,
                "demo",
                "default",
                "Do it",
                WorkItemStatus.AWAITING_APPROVAL,
                "test",
                null,
                List.of(),
                0,
                new WorkflowRef("simple", "1.1.0"),
                "requester", false);
        return (WorkItemApi) java.lang.reflect.Proxy.newProxyInstance(
                WorkItemApi.class.getClassLoader(),
                new Class<?>[] {WorkItemApi.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("find")) {
                        return Optional.of(view);
                    }
                    if (method.getName().equals("brief")) {
                        return Optional.of(new dev.asf.workmanagement.api.BriefView(
                                UUID.randomUUID(), true, "Title", "Do it", List.of(), "digest", "ops",
                                Instant.EPOCH));
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    /** Keeps the gates in the order of opening, and the decisions that they announced. */
    private static class Gates implements GateRepository {

        final Map<UUID, Gate> stored = new LinkedHashMap<>();
        final List<GateDecidedEvent> decided = new ArrayList<>();

        Gate gate(UUID id) {
            return stored.get(id);
        }

        @Override
        public void insertIfAbsent(Gate gate) {
            stored.putIfAbsent(gate.id(), gate);
        }

        @Override
        public Optional<Gate> find(UUID id) {
            return Optional.ofNullable(stored.get(id));
        }

        @Override
        public List<Gate> findOpen() {
            return stored.values().stream()
                    .filter(gate -> gate.status() == GateStatus.OPEN)
                    .toList();
        }

        @Override
        public List<Gate> findByWorkItem(WorkItemId workItemId) {
            return new ArrayList<>(stored.values()).reversed();
        }

        @Override
        public Set<WorkItemId> withChangesRequested(java.util.Collection<WorkItemId> workItemIds) {
            throw new UnsupportedOperationException();
        }

        /** As the database does, it keeps nothing of a change that fails: the gate rejects before it changes. */
        @Override
        public boolean update(UUID id, Consumer<Gate> change) {
            var gate = stored.get(id);
            if (gate == null) {
                return false;
            }
            var before = gate.getEvents().size();
            change.accept(gate);
            gate.getEvents().stream()
                    .skip(before)
                    .filter(GateDecidedEvent.class::isInstance)
                    .map(GateDecidedEvent.class::cast)
                    .forEach(decided::add);
            return true;
        }
    }

    @Test
    void theEvidenceNamesOpenAndAcceptedFindingsAsNeedingAttention() {
        verifications = List.of(new VerificationRecord("test", Verdict.PASSED, List.of(
                new FindingRecord(Severity.MEDIUM, "tests", "ATest.java", 0, "A test file was deleted", null, null),
                new FindingRecord(Severity.HIGH, "secrets", "A.java", 3, "A credential", "guard", "example value"))));

        var items = find(open("code-owner")).evidence().items().stream()
                .filter(item -> item.check() == Evidence.Check.FINDING)
                .toList();

        assertEquals(List.of("ATest.java", "A.java:3"), items.stream().map(Evidence.Item::subject).toList());
        assertTrue(items.stream().allMatch(item -> item.mark() == Evidence.Mark.ATTENTION));
        assertTrue(items.getLast().detail().contains("accepted by guard: example value"), items.getLast().detail());
    }

    private List<Specification> specifications = List.of();

    private static final RunId EARLIER_RUN = new RunId(new UUID(2, 0));

    private static Specification specification(int number, RunId run, Specification.Coverage coverage) {
        return new Specification(
                number, "specify", "analyst", run, Instant.EPOCH, "sha-" + number, "Totals are rounded",
                List.of(new Specification.Criterion("AC-1", "Halves round up"),
                        new Specification.Criterion("AC-2", "Zero stays zero"),
                        new Specification.Criterion("AC-3", "Negative totals round too")),
                List.of("Totals are in euros"), List.of(), "", coverage);
    }

    /** A gate about the second version, which its run wrote. */
    private UUID openForSpecification() {
        specifications = List.of(specification(1, EARLIER_RUN, null), specification(2, RUN, null));
        return open("requester");
    }

    @Test
    void theGateAfterWorkFromABriefIsAboutTheChangeAndShowsItsCriteria() {
        specifications = List.of(new Specification(
                1, null, "", null, Instant.EPOCH, "digest", "Update",
                List.of(new Specification.Criterion("C1", "It is updated")), List.of(), List.of(), "", null));

        var gate = gates.gate(open("code-owner"));

        assertEquals(GateSubject.CHANGE, gate.subject());
        assertTrue(gate.evidence().items().stream().anyMatch(item -> item.toString().contains("It is updated")));
        var version = versions().getFirst();
        assertEquals("ops", version.approvedBy());
        assertEquals(Instant.EPOCH, version.approvedAt());
    }

    @Test
    void onlyTheRequesterDecidesAboutASpecification() {
        // Neither roles nor commits on the branch matter here.
        authors = List.of("alice-gh", "requester-gh");
        roles.put("requester", Set.of());
        var id = openForSpecification();

        assertEquals(GateSubject.SPECIFICATION, find(id).subject());
        assertEquals("sha-2", find(id).changeDigest());
        assertEquals(List.of(), find(id).authors());
        for (var user : List.of("alice", "carol", "operator")) {
            for (var role : List.of("requester", "code-owner")) {
                assertEquals(Optional.of(GateRejection.ONLY_REQUESTER), approve(id, user, role, "sha-2"), user);
            }
            assertEquals(GateRejection.ONLY_REQUESTER, find(id, user).decidable().rejection());
            assertTrue(decidable(user).isEmpty());
        }
        assertEquals(Set.of("requester"), find(id, "requester").decidable().roles());
        assertEquals(List.of(id), decidable("requester"));

        assertEquals(Optional.empty(), approve(id, "requester", "requester", "sha-2"));

        assertEquals(GateStatus.APPROVED, gates.gate(id).status());
        assertEquals("requester", gates.decided.getFirst().approver());
        assertEquals("sha-2", find(id).decisions().getFirst().changeDigest());
        agreeOnClosed(id);
    }

    private void agreeOnClosed(UUID id) {
        assertEquals(Optional.of(GateRejection.CLOSED), approve(id, "requester", "requester", "sha-2"));
        assertTrue(decidable("requester").isEmpty());
    }

    @Test
    void aDecisionAboutASpecificationNamesItsVersionAndTheRoleOfTheRequester() {
        var id = openForSpecification();

        assertEquals(Optional.of(GateRejection.OTHER_CHANGE), approve(id, "requester", "requester", "sha-1"));
        assertEquals(Optional.of(GateRejection.OTHER_CHANGE), approve(id, "requester", "requester", CHANGE.digest()));
        // Also with that role in the users file: it is not asked here.
        assertEquals(Optional.of(GateRejection.ROLE_NOT_MISSING), approve(id, "requester", "code-owner", "sha-2"));
        assertEquals(GateStatus.OPEN, gates.gate(id).status());
        assertTrue(gates.gate(id).decisions().isEmpty());
    }

    @Test
    void onlyTheRequesterSignsASpecification() {
        signed = true;
        specifications = List.of(specification(1, RUN, null));
        var id = open("requester");

        assertEquals(
                Optional.of(GateRejection.ONLY_REQUESTER),
                sign(id, "alice", "requester", gates.gate(id).changeDigest()));
        assertEquals(
                Optional.of(GateRejection.SIGNATURE_REQUIRED),
                approve(id, "requester", "requester", gates.gate(id).changeDigest()));
        assertEquals(Optional.empty(), sign(id, "requester", "requester", gates.gate(id).changeDigest()));

        assertEquals("I approve this specification as requester", find(id).decisions().getFirst().meaning());
    }

    @Test
    void theRequesterAsksForAnotherVersionWithAComment() {
        var id = openForSpecification();
        var handler = new RequestGateChangesCommandHandler(gates, approvers(), delivery(), clock);

        assertEquals(
                Optional.of(GateRejection.NO_COMMENT),
                rejection(handler.handle(
                        new RequestGateChangesCommand(id, "requester", "requester", "sha-2", " "))));
        assertEquals(
                Optional.empty(),
                rejection(handler.handle(
                        new RequestGateChangesCommand(id, "requester", "requester", "sha-2", "Round down"))));

        assertEquals(GateStatus.CHANGES_REQUESTED, gates.gate(id).status());
        assertEquals("Round down", gates.decided.getFirst().comment());
    }

    /** Whatever a definition says: the exception rests on what the run of the gate wrote. */
    @Test
    void theRequesterNeverDecidesAboutAChangeThatAsksForThem() {
        // The specification was written by an earlier run, so this gate is about the change.
        specifications = List.of(specification(1, EARLIER_RUN, null));
        roles.put("alice", Set.of("requester"));
        var id = open("requester");

        assertEquals(GateSubject.CHANGE, find(id).subject());
        assertEquals(CHANGE.digest(), find(id).changeDigest());
        assertEquals(Optional.of(GateRejection.REQUESTER), approve(id, "requester", "requester"));
        assertEquals(Optional.of(GateRejection.REQUESTER), requestChanges(id, "requester", "requester", "x"));
        assertEquals(Optional.of(GateRejection.NOT_AN_APPROVER), approve(id, "carol", "requester"));
        assertTrue(decidable("requester").isEmpty());
        assertEquals(GateStatus.OPEN, gates.gate(id).status());
    }

    @Test
    void theEvidenceOfASpecificationIsItsVersionAndItsAssumptions() {
        var items = find(openForSpecification()).evidence().items();

        assertEquals(
                List.of(
                        new Evidence.Item(
                                Evidence.Check.SPECIFICATION, Evidence.Mark.PASSED, "specify", "analyst", "Version 2"),
                        new Evidence.Item(
                                Evidence.Check.ASSUMPTION, Evidence.Mark.ATTENTION, null, "analyst",
                                "Totals are in euros")),
                items);
    }

    @Test
    void anOpenCriterionNeedsAttentionAndHoldsNothing() {
        specifications = List.of(specification(1, EARLIER_RUN, new Specification.Coverage("tester", List.of(
                new Specification.CriterionCoverage("AC-1", Specification.State.COVERED, List.of("A", "B"), ""),
                new Specification.CriterionCoverage("AC-2", Specification.State.NOT_COVERED, List.of(), "no fixture"),
                new Specification.CriterionCoverage("AC-3", Specification.State.NOT_REPORTED, List.of(), "")))));
        var id = open("code-owner");

        assertEquals(
                List.of(
                        new Evidence.Item(Evidence.Check.CRITERION, Evidence.Mark.PASSED, "AC-1", "tester",
                                "Halves round up\nCovered by A, B"),
                        new Evidence.Item(Evidence.Check.CRITERION, Evidence.Mark.ATTENTION, "AC-2", "tester",
                                "Zero stays zero\nNot covered: no fixture"),
                        new Evidence.Item(Evidence.Check.CRITERION, Evidence.Mark.ATTENTION, "AC-3", "tester",
                                "Negative totals round too\nNot reported")),
                criteria(id));
        assertEquals(Optional.empty(), approve(id, "alice", "code-owner"));
        assertEquals(GateStatus.APPROVED, gates.gate(id).status());
    }

    @Test
    void criteriaThatNobodyTestedAreNotShownAsCovered() {
        specifications = List.of(specification(1, EARLIER_RUN, null));

        assertTrue(criteria(open("code-owner")).stream().allMatch(item -> item.mark() == Evidence.Mark.ATTENTION
                && item.detail().endsWith("Not reported")));
    }

    private List<Evidence.Item> criteria(UUID id) {
        return find(id).evidence().items().stream()
                .filter(item -> item.check() == Evidence.Check.CRITERION)
                .toList();
    }

    @Test
    void eachVersionSaysWhoApprovedItAlsoWhenTwoHaveTheSameText() {
        // Both versions have the text, and so the digest, of the first.
        var first = specification(1, EARLIER_RUN, null);
        var second = new Specification(
                2, "specify", "analyst", RUN, Instant.EPOCH, first.sha256(), first.summary(), first.criteria(),
                first.assumptions(), first.outOfScope(), "", null);
        specifications = List.of(first, second);
        var id = open("requester");
        approve(id, "requester", "requester", first.sha256());

        var versions = versions();

        assertEquals(List.of(first, second), versions.stream().map(SpecificationVersion::specification).toList());
        assertFalse(versions.getFirst().approved());
        assertEquals("requester", versions.getLast().approvedBy());
        assertEquals(clock.instant(), versions.getLast().approvedAt());
    }

    @Test
    void aVersionThatItsRequesterSentBackIsNotApproved() {
        var id = openForSpecification();
        new RequestGateChangesCommandHandler(gates, approvers(), delivery(), clock)
                .handle(new RequestGateChangesCommand(id, "requester", "requester", "sha-2", "Round down"));

        assertTrue(versions().stream().noneMatch(SpecificationVersion::approved));
        specifications = List.of();
        assertEquals(List.of(), versions());
    }

    @SuppressWarnings("unchecked")
    private List<SpecificationVersion> versions() {
        StageResults results = new StageResults() {
            @Override
            public Results of(WorkItemId workItem) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Specification> specifications(WorkItemId workItem) {
                return specifications;
            }
        };
        return (List<SpecificationVersion>) new FindWorkItemSpecificationsQueryHandler(results, gates, workItems())
                .handle(new FindWorkItemSpecificationsQuery(WORK_ITEM))
                .getResponse();
    }

}
