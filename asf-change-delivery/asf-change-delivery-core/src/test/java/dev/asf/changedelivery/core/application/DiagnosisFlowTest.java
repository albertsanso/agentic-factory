package dev.asf.changedelivery.core.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.Diagnosis;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.BuildJudge;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.DiagnosabilityCheck;
import dev.asf.changedelivery.core.DiagnosabilityCheck.Kind;
import dev.asf.changedelivery.core.DiagnosisPosting;
import dev.asf.changedelivery.core.application.finddiagnosability.FindDiagnosabilityQuery;
import dev.asf.changedelivery.core.application.finddiagnosability.FindDiagnosabilityQueryHandler;
import dev.asf.changedelivery.core.application.opendiagnosis.OpenDiagnosisCommand;
import dev.asf.changedelivery.core.application.opendiagnosis.OpenDiagnosisCommandHandler;
import dev.asf.changedelivery.core.application.preparediagnosis.PrepareDiagnosisCommand;
import dev.asf.changedelivery.core.application.preparediagnosis.PrepareDiagnosisCommandHandler;
import dev.asf.changedelivery.core.domain.event.DiagnosisPostedEvent;
import dev.asf.changedelivery.core.domain.event.DiagnosisPreparedEvent;
import dev.asf.changedelivery.core.domain.model.DiagnosisState;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost.Build;
import dev.asf.changedelivery.core.domain.port.SourceHost.Check;
import dev.asf.changedelivery.core.domain.port.SourceHost.CommitComment;
import dev.asf.changedelivery.core.domain.port.SourceHost.CommitSummary;
import dev.asf.changedelivery.core.domain.port.SourceHost.PullRequestState;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.junit.jupiter.api.Test;

/** From the request of a diagnosis to its comment, on fake ports. */
class DiagnosisFlowTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));
    private static final RunId RUN = new RunId(new UUID(0, 2));
    private static final Clock CLOCK = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);

    private final InMemoryDiagnoses diagnoses = new InMemoryDiagnoses();
    private final InMemoryBuildFailures failures = new InMemoryBuildFailures();
    private final InMemoryChangeSets changeSets = new InMemoryChangeSets(ID);
    private final FakeHost host = new FakeHost();
    private final FakeWorkspace workspace = new FakeWorkspace();
    private final DeliveryTargets targets = name -> name.equals("demo")
            ? Optional.of(new DeliveryTarget("acme/demo", "main", List.of(), true, true))
            : Optional.empty();
    private final List<CodeChange> imported = new ArrayList<>();
    private final List<String> closed = new ArrayList<>();
    private final List<String> blocked = new ArrayList<>();
    private WorkItemStatus status = WorkItemStatus.RECEIVED;
    private Diagnosis written = new Diagnosis(
            RUN, "code", true, "Ask @maintainer, this closes #1 <!-- hidden", List.of(),
            List.of(new Diagnosis.Suspect("c1", "it"), new Diagnosis.Suspect("made-up", "no")), "", "read the log");

    private final DeliverChangeTest.WorkItems workItems = new DeliverChangeTest.WorkItems(() -> status) {

        @Override
        public Optional<WorkItemView> find(WorkItemId id) {
            return Optional.of(new WorkItemView(
                    id, "demo", "default", "Diagnose", status, null, null, List.of(), 0,
                    new WorkflowRef("diagnosis", "1.0.0"), "factory", false));
        }

        @Override
        public void closed(WorkItemId id, String reason) {
            closed.add(reason);
        }

        @Override
        public void block(WorkItemId id, RunId runId, String reason, List<String> roundsUsedBy) {
            blocked.add(reason);
        }
    };

    private final RunApi runs = new RunApi() {

        @Override
        public void requestTrial(RunId runId, AgentTask task, String version, String baseCommit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void request(RunId runId, AgentTask task) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void cancel(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void importChange(WorkItemId workItemId, UUID importId, CodeChange change) {
            imported.add(change);
        }

        @Override
        public Optional<CodeChange> changes(WorkItemId workItemId) {
            return Optional.empty();
        }
    };

    private final StageResults results = new StageResults() {

        @Override
        public Results of(WorkItemId workItemId) {
            return new Results(Optional.empty(), List.of(), Optional.empty());
        }

        @Override
        public Optional<Diagnosis> diagnosis(WorkItemId workItemId) {
            return Optional.of(written);
        }
    };

    private final DiagnosisPosting posting =
            new DiagnosisPosting(diagnoses, targets, workItems, results, failures, host, _ -> Optional.empty());

    private void open(Integer number) {
        assertTrue(new OpenDiagnosisCommandHandler(diagnoses, targets, CLOCK)
                .handle(new OpenDiagnosisCommand(
                        ID, "demo", "c1", number, number == null ? null : "https://example.test/pull/7",
                        number == null ? "main" : null, null))
                .isSuccess());
    }

    private void prepare() {
        new PrepareDiagnosisCommandHandler(
                        diagnoses, changeSets, targets, workItems, runs, host, workspace,
                        new BuildJudge(host, failures, CLOCK), posting)
                .handle(new PrepareDiagnosisCommand(ID));
    }

    private void post() {
        posting.post(RUN, workItems.find(ID).orElseThrow(), diagnoses.find(ID).orElseThrow());
    }

    private DiagnosisState state() {
        return diagnoses.find(ID).orElseThrow().state();
    }

    private void build(String conclusion, int attempt) {
        var failed = "failure".equals(conclusion);
        host.checks = List.of(
                new Check("build", conclusion != null, failed, null, "boom", conclusion, 7, "https://ci/1"));
        host.buildsOf.put("c1", List.of(new Build(70, 7, attempt, conclusion != null)));
    }

    private void brokenBranch() {
        host.since = List.of(new CommitSummary("c1", "Break it", "alice", "alice"));
        build("failure", 2);
        open(null);
        prepare();
    }

    private long count(Class<?> type) {
        return diagnoses.published.stream().filter(type::isInstance).count();
    }

    @Test
    void aBrokenBranchStartsAtTheFailedCommitAndIsImportedOnce() {
        brokenBranch();
        prepare();

        assertEquals(1, imported.size());
        assertEquals("c1", imported.getFirst().baseCommit());
        assertTrue(imported.getFirst().patch().isBlank());
        assertEquals(1, count(DiagnosisPreparedEvent.class));
        var build = diagnoses.find(ID).orElseThrow().build();
        assertTrue(build.repeated());
        assertEquals("alice", build.author());
    }

    @Test
    void aFlakyBuildIsPostedWithoutAgentAfterItsRepetition() {
        host.since = List.of(new CommitSummary("c1", "s", "alice", "alice"));
        build("failure", 1);
        open(null);
        prepare();
        assertEquals(DiagnosisState.REPEATING, state());
        assertEquals(List.of(ID), diagnoses.findRepeating());

        build("success", 2);
        prepare();
        prepare();

        assertTrue(imported.isEmpty());
        assertEquals(DiagnosisState.POSTED, state());
        assertEquals(1, host.commitComments.get("c1").size());
        assertTrue(host.commitComments.get("c1").getFirst().body().contains("flaky"));
        var event = (DiagnosisPostedEvent) diagnoses.published.getLast();
        assertTrue(event.flaky());
        assertEquals(null, event.runId());
    }

    @Test
    void aClosedPullRequestCancelsAndACancelledWorkItemStartsNothing() {
        host.state = new PullRequestState(
                false, false, null, "c1", "main", "clean", null, "acme/demo", "a", "t", "b", "u");
        open(7);
        prepare();
        assertEquals(List.of("pull request closed"), closed);
        assertEquals(DiagnosisState.WITHDRAWN, state());

        diagnoses.rows.clear();
        open(null);
        status = WorkItemStatus.CANCELLED;
        prepare();
        assertEquals(DiagnosisState.WITHDRAWN, state());
        assertTrue(imported.isEmpty());
    }

    @Test
    void aBuildThatPassesMeanwhileBlocksAndAFailureThatMayPassIsRetried() {
        build("success", 1);
        open(null);
        host.unavailable = new IllegalStateException("timeout");
        try {
            prepare();
        } catch (IllegalStateException expected) {
            // The outbox delivers the event again.
        }
        assertTrue(blocked.isEmpty());
        host.unavailable = null;
        prepare();

        assertEquals(1, blocked.size());
        assertEquals(DiagnosisState.FAILED, state());
    }

    @Test
    void theCommentIsPostedOnceAndItsWordsDoNothing() {
        brokenBranch();
        post();
        post();

        var comments = host.commitComments.get("c1");
        assertEquals(1, comments.size());
        var body = comments.getFirst().body();
        assertTrue(body.contains("a suspicion of an agent"), body);
        assertTrue(body.contains("`c1`: it"), body);
        assertFalse(body.contains("made-up"), body);
        assertFalse(body.contains("<!-- hidden"), body);
        assertFalse(body.contains(" @maintainer"), body);
        assertFalse(body.contains("closes #1 "), body);
    }

    @Test
    void aCommentThatIsThereAfterACrashIsAdoptedAndOneByAnotherIsNot() {
        brokenBranch();
        var marker = dev.asf.changedelivery.core.DiagnosisText.marker(ID);
        host.commitComments.put("c1", new ArrayList<>(List.of(new CommitComment("mallory", marker, "theirs"))));
        post();
        assertEquals(2, host.commitComments.get("c1").size());

        diagnoses.rows.clear();
        brokenBranch();
        post();
        assertEquals(2, host.commitComments.get("c1").size());
        assertEquals(DiagnosisState.POSTED, state());
    }

    @Test
    void aRefusedCommentBlocksAndARetryPostsTheSameDiagnosis() {
        brokenBranch();
        host.refusePosting = new DeliveryRefused("no access");
        post();
        assertEquals(DiagnosisState.FAILED, state());

        host.refusePosting = null;
        post();

        assertEquals(DiagnosisState.POSTED, state());
        assertEquals(1, imported.size());
    }

    @Test
    void refusesEveryUnsuitableRequestOfAPullRequest() {
        assertRefused(Kind.NOT_CONFIGURED, "other");
        host.state = state(true, "someone/demo");
        assertRefused(Kind.FORK, "demo");
        host.state = state(false, "acme/demo");
        assertRefused(Kind.NOT_OPEN, "demo");
        host.state = state(true, "acme/demo");
        build(null, 1);
        assertRefused(Kind.RUNNING, "demo");
        build("success", 1);
        assertRefused(Kind.NOTHING_FAILED, "demo");
        build("failure", 1);
        assertInstanceOf(DiagnosabilityCheck.Diagnosable.class, check("demo"));
        assertTrue(host.reruns.isEmpty());
        open(7);
        assertRefused(Kind.IN_PROGRESS, "demo");
        host.unavailable = new IllegalStateException("timeout");
        assertInstanceOf(DiagnosabilityCheck.Unavailable.class, check("demo"));
    }

    private static PullRequestState state(boolean open, String headRepository) {
        return new PullRequestState(
                open, false, null, "c1", "main", "clean", null, headRepository, "a", "t", "b", "u");
    }

    private void assertRefused(Kind kind, String repository) {
        assertEquals(kind, ((DiagnosabilityCheck.Refused) check(repository)).kind());
    }

    private DiagnosabilityCheck check(String repository) {
        DomainQueryResponse<DiagnosabilityCheck> response =
                new FindDiagnosabilityQueryHandler(targets, changeSets, diagnoses, host)
                        .handle(new FindDiagnosabilityQuery(repository, 7));
        return response.getResponse();
    }

    @Test
    void theCommentOnAPullRequestSaysThatNewerCommitsExistAndNoneIsPostedWhenItIsClosed() {
        host.state = state(true, "acme/demo");
        build("failure", 2);
        open(7);
        prepare();
        host.state = new PullRequestState(
                true, false, null, "c2", "main", "clean", null, "acme/demo", "a", "t", "b", "u");
        post();

        assertEquals(1, host.posted.size());
        assertTrue(host.posted.getFirst().body().contains("Newer commits"));
        assertTrue(host.posted.getFirst().comments().isEmpty());

        diagnoses.rows.clear();
        host.state = state(true, "acme/demo");
        open(7);
        prepare();
        host.state = state(false, "acme/demo");
        post();

        assertEquals(1, host.posted.size());
        assertEquals(List.of("pull request closed"), closed);
        assertEquals(DiagnosisState.WITHDRAWN, state());
    }

    @Test
    void theCommentOnABranchSaysThatALaterCommitHasPassed() {
        brokenBranch();
        new DiagnosisPosting(
                        diagnoses, targets, workItems, results, failures, host,
                        _ -> Optional.of("A later commit of the branch has passed since."))
                .post(RUN, workItems.find(ID).orElseThrow(), diagnoses.find(ID).orElseThrow());

        assertTrue(host.commitComments.get("c1").getFirst().body().contains("A later commit of the branch"));
    }
}
