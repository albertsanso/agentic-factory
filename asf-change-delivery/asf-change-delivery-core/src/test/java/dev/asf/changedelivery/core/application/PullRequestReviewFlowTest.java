package dev.asf.changedelivery.core.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.AgentReport;
import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.LinesRefused;
import dev.asf.changedelivery.core.ReviewCheck;
import dev.asf.changedelivery.core.ReviewCheck.Kind;
import dev.asf.changedelivery.core.ReviewPosting;
import dev.asf.changedelivery.core.ReviewText;
import dev.asf.changedelivery.core.application.findreviewability.FindReviewabilityQuery;
import dev.asf.changedelivery.core.application.findreviewability.FindReviewabilityQueryHandler;
import dev.asf.changedelivery.core.application.importpullrequest.ImportPullRequestCommand;
import dev.asf.changedelivery.core.application.importpullrequest.ImportPullRequestCommandHandler;
import dev.asf.changedelivery.core.application.openreview.OpenReviewCommand;
import dev.asf.changedelivery.core.application.openreview.OpenReviewCommandHandler;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommand;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommandHandler;
import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestImportedEvent;
import dev.asf.changedelivery.core.domain.event.ReviewPostedEvent;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ReviewState;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost.PullRequestState;
import dev.asf.changedelivery.core.domain.port.SourceHost.Review;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** From the request of a review to its posting, on fake ports. */
class PullRequestReviewFlowTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));
    private static final RunId RUN = new RunId(new UUID(0, 2));
    private static final String DIFF = """
            diff --git a/A.java b/A.java
            new file mode 100644
            --- /dev/null
            +++ b/A.java
            @@ -0,0 +1 @@
            +class A {}
            """;

    private final InMemoryReviews reviews = new InMemoryReviews();
    private final InMemoryChangeSets changeSets = new InMemoryChangeSets(ID);
    private final FakeHost host = new FakeHost();
    private final FakeWorkspace workspace = new FakeWorkspace();
    private final DeliveryTargets targets =
            name -> name.equals("demo") ? Optional.of(new DeliveryTarget("acme/demo", "main")) : Optional.empty();
    private final List<CodeChange> imported = new ArrayList<>();
    private final List<String> closed = new ArrayList<>();
    private final List<String> blocked = new ArrayList<>();
    private WorkItemStatus status = WorkItemStatus.RECEIVED;
    private List<AgentReport> reports = List.of(report("pull-request-reviewer", finding("A.java", 1, "bug")));

    private final DeliverChangeTest.WorkItems workItems = new DeliverChangeTest.WorkItems(() -> status) {

        @Override
        public Optional<WorkItemView> find(WorkItemId id) {
            return Optional.of(new WorkItemView(
                    id, "demo", "default", "Review pull request #7", status, null, null, List.of(), 0,
                    new WorkflowRef("review", "1.0.0"), "requester", false));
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
            return imported.stream().reduce((_, later) -> later);
        }
    };

    private final StageResults results = new StageResults() {

        @Override
        public Results of(WorkItemId workItemId) {
            return new Results(runs.changes(workItemId), List.of(), Optional.empty());
        }

        @Override
        public List<AgentReport> agentReports(WorkItemId workItemId) {
            return reports;
        }
    };

    private void open() {
        assertTrue(new OpenReviewCommandHandler(reviews, targets, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .handle(new OpenReviewCommand(ID, "demo", 7, "https://example.test/pull/7"))
                .isSuccess());
    }

    private void importIt() {
        new ImportPullRequestCommandHandler(reviews, changeSets, targets, workItems, runs, host, workspace)
                .handle(new ImportPullRequestCommand(ID));
    }

    private void post() {
        new ReviewPosting(reviews, targets, workItems, results, _ -> Optional.empty(), host)
                .post(RUN, workItems.find(ID).orElseThrow(), reviews.find(ID).orElseThrow());
    }

    private void imported() {
        host.state = pullRequest("acme/demo", true, false, "head-1");
        workspace.imported = new dev.asf.changedelivery.core.domain.port.Workspace.ImportedChange(
                "merge-base-1", Patch.of(DIFF.getBytes(StandardCharsets.UTF_8)), false, List.of());
        open();
        importIt();
        status = WorkItemStatus.DELIVERING;
    }

    @Test
    void refusesEveryUnsuitableRequestWithoutFetchingACommit() {
        assertRefused(Kind.NOT_CONFIGURED, "other", 7);
        host.state = pullRequest("someone/demo", true, false, "h");
        assertRefused(Kind.FORK, "demo", 7);
        host.state = pullRequest(null, true, false, "h");
        assertRefused(Kind.FORK, "demo", 7);
        host.state = pullRequest("acme/demo", false, false, "h");
        assertRefused(Kind.NOT_OPEN, "demo", 7);
        host.state = pullRequest("acme/demo", false, true, "h");
        assertRefused(Kind.NOT_OPEN, "demo", 7);
        host.state = pullRequest("acme/demo", true, false, "h");
        var ofTheFactory = ChangeSet.createExisting(
                new WorkItemId(new UUID(0, 3)), RUN, "demo", "b", "d", "asf/x", "c", 7, "url",
                dev.asf.changedelivery.core.domain.model.ChangeSetStatus.OPEN, null, Instant.EPOCH,
                dev.asf.changedelivery.core.domain.model.Follow.NONE);
        changeSets.insertIfAbsent(ofTheFactory);
        assertRefused(Kind.OF_THE_FACTORY, "demo", 7);
        // A branch of a person may start with asf/: only a change set tells the factory's own apart.
        assertInstanceOf(ReviewCheck.Reviewable.class, check("demo", 8));
        assertTrue(workspace.imports.isEmpty());
    }

    @Test
    void namesTheOtherReviewAndAPlatformThatDoesNotAnswerIsUnavailable() {
        host.state = pullRequest("acme/demo", true, false, "h");
        open();
        var refused = (ReviewCheck.Refused) check("demo", 7);
        assertEquals(Kind.IN_PROGRESS, refused.kind());
        assertTrue(refused.reason().contains(ID.toString()));

        host.unavailable = new IllegalStateException("timeout");
        assertInstanceOf(ReviewCheck.Unavailable.class, check("demo", 7));
        host.unavailable = new DeliveryRefused("There is no pull request 7");
        assertRefused(Kind.NOT_FOUND, "demo", 7);
    }

    @Test
    void importsTheChangeAgainstTheMergeBaseOnceHoweverOftenTheEventComes() {
        imported();
        importIt();

        assertEquals(List.of("head-1 base-1 merge-base-1 false"), workspace.imports);
        assertEquals("merge-base-1", imported.getFirst().baseCommit());
        assertEquals(1, imported.size());
        assertEquals(1, reviews.published.size());
        assertInstanceOf(PullRequestImportedEvent.class, reviews.published.getFirst());
        assertEquals(ReviewState.IMPORTED, reviews.find(ID).orElseThrow().state());
    }

    @Test
    void aTransientFailureIsThrownAndAPermanentOneBlocksWithItsReason() {
        host.state = pullRequest("acme/demo", true, false, "head-1");
        open();
        workspace.transientFailure = true;
        assertThrows(IllegalStateException.class, this::importIt);
        assertEquals(ReviewState.REQUESTED, reviews.find(ID).orElseThrow().state());

        workspace.transientFailure = false;
        host.refuseCredential = "The branch of the pull request differs from its base by more than 20 MB.";
        importIt();
        assertEquals(List.of(host.refuseCredential), blocked);
        assertEquals(ReviewState.FAILED, reviews.find(ID).orElseThrow().state());
    }

    @Test
    void aCancelBeforeTheImportStartsNothing() {
        host.state = pullRequest("acme/demo", true, false, "head-1");
        open();
        status = WorkItemStatus.CANCELLED;

        importIt();

        assertTrue(imported.isEmpty());
        assertEquals(ReviewState.WITHDRAWN, reviews.find(ID).orElseThrow().state());
    }

    @Test
    void postsOneCommentReviewOnItsLines() {
        imported();

        post();
        post();

        assertEquals(1, host.posted.size());
        var posted = host.posted.getFirst();
        assertEquals("head-1", posted.commit());
        assertEquals(1, posted.comments().size());
        assertTrue(posted.body().contains(ReviewText.marker(ID)));
        assertEquals(ReviewState.POSTED, reviews.find(ID).orElseThrow().state());
        // The second call records the outcome again.
        assertEquals(2, reviews.published.stream().filter(ReviewPostedEvent.class::isInstance).count());
    }

    @Test
    void adoptsAReviewThatItPostedBeforeACrashAndIgnoresTheMarkerOfSomeoneElse() {
        imported();
        host.reviews = List.of(new Review(1, "mallory", "COMMENTED", ReviewText.marker(ID), List.of(), "theirs"));
        host.afterPosting = () -> {
            throw new IllegalStateException("The process dies here");
        };
        assertThrows(IllegalStateException.class, this::post);
        assertEquals(ReviewState.IMPORTED, reviews.find(ID).orElseThrow().state());
        host.afterPosting = () -> {};

        post();

        assertEquals(1, host.posted.size());
        var review = reviews.find(ID).orElseThrow();
        assertEquals(ReviewState.POSTED, review.state());
        assertTrue(review.reviewUrl().contains("#review-"), review.reviewUrl());
    }

    @Test
    void aRefusedLineGivesOneReviewWithEverythingInTheSummary() {
        imported();
        host.refuseLines = new LinesRefused("line");

        post();

        assertEquals(1, host.posted.size());
        assertTrue(host.posted.getFirst().comments().isEmpty());
        assertTrue(host.posted.getFirst().body().contains("bug"));
    }

    @Test
    void aClosedOrMergedPullRequestGetsNothingAndEndsTheWorkItem() {
        imported();
        host.state = pullRequest("acme/demo", false, true, "head-1");

        post();

        assertTrue(host.posted.isEmpty());
        assertEquals(List.of("pull request merged"), closed);
        assertEquals(ReviewState.WITHDRAWN, reviews.find(ID).orElseThrow().state());
    }

    @Test
    void aPermanentFailureBlocksAndARetryPostsTheSameReview() {
        imported();
        host.refusePosting = new DeliveryRefused("GitHub does not allow it");

        post();

        var failed = reviews.find(ID).orElseThrow();
        assertEquals(ReviewState.FAILED, failed.state());
        assertInstanceOf(DeliveryFailedEvent.class, reviews.published.getLast());
        var findings = failed.findings();

        host.refusePosting = null;
        post();

        assertEquals(1, host.posted.size());
        assertEquals(findings, reviews.find(ID).orElseThrow().findings());
    }

    @Test
    void aCancelBeforePostingPostsNothingAndAllowsANewRequest() {
        imported();

        new WithdrawChangeSetCommandHandler(changeSets, targets, host, reviews)
                .handle(new WithdrawChangeSetCommand(ID));
        post();

        assertTrue(host.posted.isEmpty());
        assertFalse(reviews.findInProgress("acme/demo", 7).isPresent());
    }

    private ReviewCheck check(String repository, int number) {
        return new FindReviewabilityQueryHandler(targets, changeSets, reviews, host)
                .handle(new FindReviewabilityQuery(repository, number))
                .getResponse();
    }

    private void assertRefused(Kind kind, String repository, int number) {
        var refused = assertInstanceOf(ReviewCheck.Refused.class, check(repository, number));
        assertEquals(kind, refused.kind(), refused.reason());
    }

    private static PullRequestState pullRequest(String headRepository, boolean open, boolean merged, String head) {
        return new PullRequestState(
                open, merged, null, head, "main", "clean", null, headRepository, "someone", "Add", "Please",
                "https://example.test/pull/7");
    }

    private static AgentReport report(String role, AgentReport.Finding... findings) {
        return new AgentReport("review", role, "Checked", List.of(findings), List.of(), List.of());
    }

    private static AgentReport.Finding finding(String path, int line, String problem) {
        return new AgentReport.Finding("high", "correctness", path, line, problem, "c");
    }
}
