package dev.asf.governance.core.application.findprovenance;

import java.util.Set;
import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.application.InMemorySamples;
import dev.asf.changedelivery.api.PullRequestMerged;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.RunHistory;
import dev.asf.changedelivery.api.ReleaseRecords;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.DeliveryStatus;
import dev.asf.changedelivery.api.PullRequestView;
import dev.asf.governance.core.Provenance;
import dev.asf.governance.core.ProvenanceComposer;
import dev.asf.governance.core.domain.model.ActorSource;
import dev.asf.governance.core.domain.model.AuditEntry;
import dev.asf.governance.core.domain.model.Decision;
import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.model.StoredAuditEntry;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class FindProvenanceTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));
    private static final RunId RUN = new RunId(new UUID(0, 2));
    private static final RunId TEST_RUN = new RunId(new UUID(0, 3));
    private static final UUID CALL = new UUID(0, 4);
    private static final UUID TEST_CALL = new UUID(0, 5);
    private static final Instant T = Instant.parse("2026-12-19T10:00:00Z");
    private static final String HASH = "a".repeat(64);

    private final List<StoredAuditEntry> entries = new ArrayList<>();
    private final List<Gate> gates = new ArrayList<>();
    private final List<RunHistory.RunRecord> runs = new ArrayList<>();
    private final List<dev.asf.workmanagement.api.TaskView> planned = new ArrayList<>();
    private final dev.asf.workmanagement.api.TaskApi tasks =
            (dev.asf.workmanagement.api.TaskApi) java.lang.reflect.Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[] {dev.asf.workmanagement.api.TaskApi.class},
                    (_, method, _) -> {
                        assertEquals("tasks", method.getName());
                        return List.copyOf(planned);
                    });
    private RiskAssessment assessment;
    private PullRequestView pullRequest;
    private final InMemorySamples samples = new InMemorySamples();
    private WorkItemStatus status = WorkItemStatus.DONE;

    @Test
    void aCompleteChainLeadsFromTheIntentToTheMergeCommitAndNamesNoMissingLink() {
        complete();

        var provenance = ask();

        assertEquals("Add a health check", provenance.intent());
        assertEquals("ann", provenance.requester());
        assertEquals(2, provenance.runs().size());
        var implement = provenance.runs().getFirst();
        assertEquals("coder", implement.agentRole());
        assertEquals("1.2.0", implement.agentVersion());
        assertEquals(HASH, implement.modelCalls().getFirst().contentSha256());
        assertEquals(2, provenance.risk().tier());
        assertEquals("1.2.0", provenance.risk().policyVersion());
        assertEquals("APPROVED", provenance.approval().state());
        assertEquals("bob", provenance.gates().getFirst().decisions().getFirst().approver());
        assertEquals("abc", provenance.delivery().mergeCommit());
        assertEquals("merger-gh", provenance.delivery().mergedBy());
        assertEquals("GITHUB", provenance.delivery().mergedBySource());
        assertEquals(
                List.of("ann", "bob", "merger-gh"), provenance.actions().stream().map(Provenance.Action::actor).toList());
        assertTrue(provenance.missing().isEmpty(), provenance.missing().toString());
    }

    @Test
    void aChangeOfACampaignLeadsToItAndToWhoApprovedItsBrief() {
        var campaign = UUID.randomUUID();
        brief = new dev.asf.workmanagement.api.BriefView(
                campaign, true, "Title", "Do it", List.of(), "digest", "olga", java.time.Instant.EPOCH);
        complete();

        var provenance = ask();

        assertEquals(
                new Provenance.Campaign(campaign, "digest", "olga", java.time.Instant.EPOCH, true),
                provenance.campaign());
        assertTrue(provenance.missing().isEmpty(), provenance.missing().toString());
    }

    @Test
    void plannedWorkNamesThePlanItsTasksAndTheRunsThatResolvedConflicts() {
        complete();
        assertNull(ask().plan());
        var planner = new RunId(new UUID(0, 20));
        var done = new RunId(new UUID(0, 21));
        var resolved = new RunId(new UUID(0, 22));
        runs.add(new RunHistory.RunRecord(
                planner, "plan", "planner", "1.0.0", "SUCCEEDED", 1, T, List.of(modelCall(CALL, true)), List.of(),
                List.of(new RunHistory.ArtifactRecord(UUID.randomUUID(), "plan", 1, 1, "f".repeat(64), 10, T))));
        runs.add(new RunHistory.RunRecord(
                done, "implement", "coder", "1.2.0", "SUCCEEDED", 1, T, List.of(modelCall(CALL, true)), List.of(),
                List.of(artifact()), "T2", false));
        runs.add(new RunHistory.RunRecord(
                resolved, "implement", "coder", "1.2.0", "SUCCEEDED", 1, T, List.of(modelCall(CALL, true)), List.of(),
                List.of(artifact()), "T2", true));
        planned.add(new dev.asf.workmanagement.api.TaskView(
                "T2", "Add the page", List.of(), List.of(), dev.asf.workmanagement.api.TaskView.State.DONE, null,
                List.of(done, resolved), List.of()));
        // What the tasks came to together was assessed for a pass through their stage, which is no run.
        assessment = new RiskAssessment(
                new RunId(new UUID(0, 99)), ID, assessment.risk(), assessment.policyVersion(), null, List.of(), T);

        var provenance = ask();

        assertEquals(planner, provenance.plan().runId());
        var task = provenance.plan().tasks().getFirst();
        assertEquals("T2", task.id());
        assertEquals(List.of(done, resolved), task.runs());
        var ofTask = provenance.runs().stream().filter(run -> "T2".equals(run.task())).toList();
        assertEquals(List.of(false, true), ofTask.stream().map(Provenance.Run::resolvesConflict).toList());
        assertNull(provenance.risk().runId());
        assertEquals(List.of(), provenance.missing());
    }

    @Test
    void aChangeFromAnIssueLeadsToItAndToWhoSetTheLabel() {
        issue = new WorkItemView.Issue(
                "https://github.com/acme/demo/issues/12", 12, "octo", Instant.parse("2026-01-02T03:04:05Z"));

        var provenance = ask();

        assertEquals(12, provenance.issue().number());
        assertEquals("octo", provenance.issue().account());
        assertEquals(issue.url(), provenance.issue().url());
        assertEquals(issue.labelledAt(), provenance.issue().labelledAt());
    }

    @Test
    void anAssessmentFromBeforePoliciesHadVersionsShowsNone() {
        complete();
        assessment = new RiskAssessment(TEST_RUN, ID, assessment.risk(), null, null, List.of(), T);

        var provenance = ask();

        assertEquals(2, provenance.risk().tier());
        assertNull(provenance.risk().policyVersion());
        assertTrue(provenance.missing().isEmpty(), provenance.missing().toString());
    }

    @Test
    void workInProgressNamesNoLinkThatIsNotDueYet() {
        complete();
        status = WorkItemStatus.IN_PROGRESS;
        pullRequest = null;
        gates.clear();
        assessment = null;
        entries.removeIf(entry -> entry.entry().type().equals("PullRequestMerged"));
        runs.removeLast();
        runs.add(run(TEST_RUN, "test", "tester", "RUNNING", List.of(), List.of()));

        var provenance = ask();

        assertEquals("NONE_YET", provenance.approval().state());
        assertNull(provenance.delivery());
        assertTrue(provenance.missing().isEmpty(), provenance.missing().toString());
    }

    @Test
    void aChangeThatNeededNoApprovalSaysSoAndNamesNoMissingLink() {
        complete();
        gates.clear();
        assessment = new RiskAssessment(RUN, ID, new Risk(new RiskTier(0), List.of(), List.of()), PolicyVersion.parse("1.2.0"), null, List.of(), T);

        var provenance = ask();

        assertEquals("NOT_NEEDED", provenance.approval().state());
        assertTrue(provenance.gates().isEmpty());
        assertTrue(provenance.missing().isEmpty());
    }

    @Test
    void theApprovalOfASpecificationSaysNothingAboutTheChange() {
        complete();
        gates.clear();
        var specified = new RunId(new UUID(0, 8));
        gates.add(gate(
                GateStatus.APPROVED,
                GateSubject.SPECIFICATION,
                specified,
                List.of(new Decision("requester", "ann", true, null, "digest", T))));
        assessment = new RiskAssessment(specified, ID, new Risk(new RiskTier(0), List.of(), List.of()), PolicyVersion.parse("1.2.0"), null, List.of(), T);
        assertEquals("NONE_YET", ask().approval().state());

        assessment = new RiskAssessment(RUN, ID, new Risk(new RiskTier(0), List.of(), List.of()), PolicyVersion.parse("1.2.0"), null, List.of(), T);
        var provenance = ask();

        assertEquals("NOT_NEEDED", provenance.approval().state());
        assertEquals("SPECIFICATION", provenance.gates().getFirst().subject());
        assertEquals("ann", provenance.gates().getFirst().decisions().getFirst().approver());
    }

    @Test
    void workFromBeforeTheJournalSaysThatActionsAndHashesAreNotRecorded() {
        complete();
        entries.clear();

        var provenance = ask();

        assertEquals(List.of("JOURNAL"), provenance.missing().stream().map(Provenance.Missing::link).toList());
        assertNull(provenance.runs().getFirst().modelCalls().getFirst().contentSha256());
        assertNull(provenance.delivery().mergedBy());
        assertTrue(provenance.actions().isEmpty());
    }

    @Test
    void aMergerTheMissingPlatformDidNotNameIsNamedAsMissing() {
        complete();
        entries.removeIf(entry -> entry.entry().type().equals("PullRequestMerged"));
        add("PullRequestMerged", null, null, Map.of("mergeCommit", "abc"));

        var provenance = ask();

        assertEquals(List.of("MERGED_BY"), provenance.missing().stream().map(Provenance.Missing::link).toList());
        assertEquals("abc", provenance.delivery().mergeCommit());
    }

    @Test
    void aFinishedRunWithoutModelCallsOrReportAndACallWithoutHashAreNamed() {
        complete();
        runs.set(0, run(RUN, "implement", "coder", "SUCCEEDED", List.of(), List.of()));
        entries.removeIf(entry -> entry.entry().type().equals("ModelUsageRecorded") && entry.entry().detail().get("callId").equals(TEST_CALL.toString()));
        add("ModelUsageRecorded", null, null, Map.of("callId", TEST_CALL.toString()));

        var links = ask().missing().stream().map(Provenance.Missing::link).sorted().toList();

        assertEquals(List.of("ARTIFACT", "CONTENT_HASH", "MODEL_CALLS"), links);
    }

    @Test
    void deletedContentIsNotMissingAndSaysThatItIsDeleted() {
        complete();
        runs.set(0, run(RUN, "implement", "coder", "SUCCEEDED", List.of(modelCall(CALL, false)), List.of(artifact())));

        var call = ask().runs().getFirst().modelCalls().getFirst();

        assertEquals(HASH, call.contentSha256());
        assertFalse(call.contentStored());
        assertTrue(call.contentDeleted());
        assertTrue(ask().missing().isEmpty());
    }

    @Test
    void theAnswerHoldsNoCommentOrContent() {
        complete();
        var decision = new Decision("code-owner", "bob", false, "SECRET comment", "digest", T);
        gates.clear();
        gates.add(gate(GateStatus.CHANGES_REQUESTED, decision));

        assertFalse(ask().toString().contains("SECRET"));
        assertEquals("CHANGES_REQUESTED", ask().approval().state());
    }

    @Test
    void aMergeOfTheFactoryShowsWhatItRestedOnAndItsReviewAndNamesNoPersonAsMissing() {
        complete();
        entries.removeIf(entry -> entry.entry().type().equals("PullRequestMerged"));
        add("PullRequestMerged", null, null, Map.of("mergeCommit", "abc"));
        pullRequest = new PullRequestView(
                ID, DeliveryStatus.MERGED, 7, "https://github.test/pull/7", "asf/branch", "head", null, "abc", T,
                List.of(), true, new PullRequestMerged.Grounds("head", 0, "1.2.0", List.of("test")));
        var sample = MergeSample.draw(ID, "default", "ann", "abc", T, true);
        sample.review("bob", Set.of("code-owner"), "abc", false, null, T);
        samples.insertIfAbsent(sample);

        var provenance = ask();

        assertEquals(List.of(), provenance.missing());
        var automatic = provenance.delivery().automatic();
        assertEquals(List.of("test"), automatic.checks());
        assertEquals(0, automatic.tier());
        assertEquals("PASSED", automatic.review());
        assertEquals("bob", automatic.reviewedBy());
        assertNull(provenance.delivery().mergedBy());
    }

    @Test
    void anUnknownWorkItemFails() {
        var response = new FindProvenanceQueryHandler(new ProvenanceComposer(
                        workItems(false), tasks, history(), delivery(), releaseRecords(), assessments(), gateRepository(), journal(), samples))
                .handle(new FindProvenanceQuery(ID));

        assertFalse(response.isSuccess());
    }

    @Test
    void theChainGoesOnToTheReleaseWithItsApprovals() {
        complete();
        release = new ReleaseRecords.WorkItemRelease(
                3, "1.2.0", "SIGNED", "release-digest",
                List.of(new ReleaseRecords.Decision("qa-lead", "cal", true, T, true)),
                List.of(new ReleaseRecords.Deployment("production", T, null)));

        var found = ask().release();

        assertEquals("SIGNED", found.state());
        assertEquals("1.2.0", found.version());
        assertEquals("release-digest", found.digest());
        assertEquals("cal", found.approvals().getFirst().approver());
        assertTrue(found.approvals().getFirst().signed());
    }

    @Test
    void mergedWorkThatIsInNoReleaseYetSaysSoAndNothingIsMissing() {
        complete();
        var without = ask();
        projectReleases = true;

        var found = ask();

        assertEquals(null, without.release());
        assertEquals("NOT_RELEASED", found.release().state());
        assertEquals(without.missing(), found.missing());
    }

    // ------------------------------------------------------------------------------------------------ scene

    private ReleaseRecords.WorkItemRelease release;
    private boolean projectReleases;

    private ReleaseRecords releaseRecords() {
        return new ReleaseRecords() {
            @Override
            public Optional<WorkItemRelease> of(String project, WorkItemId workItemId) {
                return Optional.ofNullable(release);
            }

            @Override
            public boolean releases(String project) {
                return projectReleases;
            }
        };
    }

    private void complete() {
        status = WorkItemStatus.DONE;
        add("IntentReceived", "ann", ActorSource.API, Map.of());
        add("ModelUsageRecorded", null, null, Map.of("callId", CALL.toString(), "contentSha256", HASH));
        add("ModelUsageRecorded", null, null, Map.of("callId", TEST_CALL.toString(), "contentSha256", HASH));
        add("GateDecided", "bob", ActorSource.API, Map.of());
        add("PullRequestMerged", "merger-gh", ActorSource.GITHUB, Map.of("mergeCommit", "abc"));
        runs.clear();
        runs.add(run(RUN, "implement", "coder", "SUCCEEDED", List.of(modelCall(CALL, true)), List.of(artifact())));
        runs.add(run(TEST_RUN, "test", "tester", "SUCCEEDED", List.of(modelCall(TEST_CALL, true)), List.of(artifact())));
        assessment = new RiskAssessment(TEST_RUN, ID, new Risk(new RiskTier(2), List.of(), List.of()), PolicyVersion.parse("1.2.0"), null, List.of(), T);
        gates.clear();
        gates.add(gate(GateStatus.APPROVED, new Decision("code-owner", "bob", true, null, "digest", T)));
        pullRequest = new PullRequestView(
                ID, DeliveryStatus.MERGED, 7, "https://github.test/pull/7", "asf/branch", "head", null, "abc", T, List.of());
    }

    private RunHistory.RunRecord run(
            RunId id,
            String stage,
            String role,
            String runStatus,
            List<RunHistory.ModelCallRecord> calls,
            List<RunHistory.ArtifactRecord> artifacts) {
        return new RunHistory.RunRecord(id, stage, role, "1.2.0", runStatus, 1, T, calls, List.of(), artifacts);
    }

    private static RunHistory.ModelCallRecord modelCall(UUID id, boolean stored) {
        return new RunHistory.ModelCallRecord(id, T, List.of("claude-opus-5-5"), stored);
    }

    private static RunHistory.ArtifactRecord artifact() {
        return new RunHistory.ArtifactRecord(UUID.randomUUID(), "report", 1, 1, "f".repeat(64), 10, T);
    }

    private static Gate gate(GateStatus gateStatus, Decision decision) {
        return gate(gateStatus, GateSubject.CHANGE, TEST_RUN, List.of(decision));
    }

    private static Gate gate(GateStatus gateStatus, GateSubject subject, RunId run, List<Decision> decisions) {
        return Gate.createExisting(
                UUID.randomUUID(),
                ID,
                "test",
                run,
                "ann",
                new RiskTier(2),
                List.of("code-owner"),
                subject,
                "digest",
                new Evidence(new RiskTier(2), List.of(), List.of()),
                T,
                gateStatus,
                decisions);
    }

    private void add(String type, String actor, ActorSource source, Map<String, String> detail) {
        entries.add(new StoredAuditEntry(
                entries.size() + 1L, AuditEntry.record(UUID.randomUUID(), T, type, ID, null, actor, source, detail)));
    }

    private Provenance ask() {
        return (Provenance) new FindProvenanceQueryHandler(new ProvenanceComposer(
                        workItems(true), tasks, history(), delivery(), releaseRecords(), assessments(), gateRepository(), journal(), samples))
                .handle(new FindProvenanceQuery(ID))
                .getResponse();
    }

    // ---------------------------------------------------------------------------------------------- fakes

    /** The brief of the campaign of the work item, or null. */
    private dev.asf.workmanagement.api.BriefView brief;

    /** The issue that asked for the work, or null. */
    private WorkItemView.Issue issue;

    private WorkItemApi workItems(boolean known) {
        var view = new WorkItemView(
                ID, "demo", "default", "Add a health check", status, "test", null, List.of(), 0,
                new WorkflowRef("simple", "1.1.0"), "ann", false, false, null, issue, null);
        return (WorkItemApi) java.lang.reflect.Proxy.newProxyInstance(
                WorkItemApi.class.getClassLoader(), new Class<?>[] {WorkItemApi.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("find")) {
                        return known ? Optional.of(view) : Optional.empty();
                    }
                    if (method.getName().equals("brief")) {
                        return Optional.ofNullable(brief);
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private ChangeDeliveryApi delivery() {
        return (ChangeDeliveryApi) java.lang.reflect.Proxy.newProxyInstance(
                ChangeDeliveryApi.class.getClassLoader(), new Class<?>[] {ChangeDeliveryApi.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("find")) {
                        return Optional.ofNullable(pullRequest);
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private RunHistory history() {
        return _ -> List.copyOf(runs);
    }

    private RiskAssessmentRepository assessments() {
        return new RiskAssessmentRepository() {
            @Override
            public List<RiskAssessment> latest(java.util.Collection<WorkItemId> workItemIds) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<RiskAssessment> find(RunId runId) {
                return Optional.empty();
            }

            @Override
            public RiskAssessment insertIfAbsent(RiskAssessment value) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<RiskAssessment> latest(WorkItemId workItemId) {
                return Optional.ofNullable(assessment);
            }

            @Override
            public List<RiskAssessment> mostRecent(int limit) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private GateRepository gateRepository() {
        return new GateRepository() {
            @Override
            public java.util.Set<WorkItemId> withChangesRequested(java.util.Collection<WorkItemId> workItemIds) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void insertIfAbsent(Gate gate) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<Gate> find(UUID id) {
                return Optional.empty();
            }

            @Override
            public List<Gate> findOpen() {
                return List.of();
            }

            @Override
            public List<Gate> findByWorkItem(WorkItemId workItemId) {
                return List.copyOf(gates);
            }

            @Override
            public boolean update(UUID id, Consumer<Gate> change) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private AuditEntryRepository journal() {
        return new AuditEntryRepository() {
            @Override
            public java.util.List<dev.asf.governance.core.WorkEnd> workEnded(java.util.Collection<WorkItemId> workItemIds) {
                throw new UnsupportedOperationException();
            }

            @Override
            public java.util.Map<WorkItemId, Integer> reworkRounds(java.util.Collection<WorkItemId> workItemIds) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<dev.asf.governance.core.WorkEnd> workEnded(Instant from, Instant until) {
                throw new UnsupportedOperationException();
            }

            @Override
            public java.util.Map<WorkItemId, Instant> lastBlocked(java.util.Collection<WorkItemId> workItemIds) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean append(AuditEntry entry) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<StoredAuditEntry> read(WorkItemId workItemId, Long afterSeq, int limit) {
                return List.of();
            }

            @Override
            public List<StoredAuditEntry> ofWorkItem(WorkItemId workItemId) {
                return List.copyOf(entries);
            }

            @Override
            public Optional<StoredAuditEntry> findByEventId(UUID eventId) {
                return Optional.empty();
            }
        };
    }
}
