package dev.asf.changedelivery.core.application;

import dev.asf.changedelivery.core.domain.model.MergeHold;
import dev.asf.changedelivery.core.domain.model.MergeState;
import dev.asf.changedelivery.core.domain.port.SourceHost.MergeAnswer;
import dev.asf.governance.api.AutomaticMerges;
import dev.asf.governance.api.MergeDecision;
import dev.asf.governance.api.MergeReason;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;
import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.changedelivery.core.BuildJudge;
import dev.asf.changedelivery.core.domain.port.SourceHost.Build;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.application.checkpullrequest.CheckPullRequestCommand;
import dev.asf.changedelivery.core.application.checkpullrequest.CheckPullRequestCommandHandler;
import dev.asf.changedelivery.core.domain.event.PullRequestClosedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestFeedbackEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestMergedEvent;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.model.FeedbackKind;
import dev.asf.changedelivery.core.domain.model.Follow;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost.Check;
import dev.asf.changedelivery.core.domain.port.SourceHost.Commit;
import dev.asf.changedelivery.core.domain.port.SourceHost.PullRequestState;
import dev.asf.changedelivery.core.domain.port.SourceHost.Review;
import dev.asf.changedelivery.core.domain.port.SourceHost.ReviewComment;
import dev.asf.changedelivery.core.domain.port.Workspace.Conflict;
import dev.asf.changedelivery.core.domain.port.Workspace.ImportedChange;
import dev.asf.changedelivery.core.domain.port.Workspace.RedoneMerge;
import dev.asf.changedelivery.core.domain.port.Workspace.ResolvedFile;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CheckPullRequestTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 7));
    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final InMemoryChangeSets changeSets = new InMemoryChangeSets(ID);
    private final FakeHost host = new FakeHost();
    private final InMemoryBuildFailures failures = new InMemoryBuildFailures();
    private final FakeWorkspace workspace = new FakeWorkspace();
    private final List<String> imported = new ArrayList<>();
    private final List<CodeChange> importedChanges = new ArrayList<>();
    private WorkItemStatus status = WorkItemStatus.IN_REVIEW;
    private boolean inReview = true;
    private DeliveryTarget target = new DeliveryTarget("acme/demo", "main");
    private int maxChars = 32_000;
    private CheckPullRequestCommandHandler check;
    /** Null where people merge everything. */
    private ProjectView.AutomaticMerge automaticMerge;
    private MergeDecision decision = new MergeDecision(List.of(), 0, "1.0.0");
    private RuntimeException governanceFails;
    private final TickingClock clock = new TickingClock();

    @BeforeEach
    void handler() {
        workspace.imported = new ImportedChange("merge-base-1", Patch.of("diff of the branch".getBytes()), false, List.of());
        host.writers.add("alice");
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, Follow.NONE));
        check = new CheckPullRequestCommandHandler(
                changeSets, _ -> Optional.of(target), new WorkItems(), new Runs(), host, workspace, clock, maxChars,
                new BuildJudge(host, failures, clock), projects(), merges());
    }

    private static final class TickingClock extends Clock {

        private Instant now = NOW;

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private Projects projects() {
        return (Projects) Proxy.newProxyInstance(
                Projects.class.getClassLoader(), new Class<?>[] {Projects.class}, (_, method, _) -> {
                    if (!method.getName().equals("find")) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    return Optional.of(new ProjectView(
                            "default", "Default", null, new WorkflowRef("simple", "2.0.0"), null, null, Map.of(), null,
                            automaticMerge));
                });
    }

    private AutomaticMerges merges() {
        return new AutomaticMerges() {
            @Override
            public MergeDecision decide(WorkItemId workItemId, RunId runId, String changeDigest) {
                assertEquals(RUN, runId);
                assertEquals("digest", changeDigest);
                if (governanceFails != null) {
                    throw governanceFails;
                }
                return decision;
            }

            @Override
            public Optional<Stop> stop() {
                return Optional.empty();
            }
        };
    }

    private void checkNow() {
        assertTrue(check.handle(new CheckPullRequestCommand(ID)).isSuccess());
    }

    private void handlerWithLimit(int chars) {
        maxChars = chars;
        handler();
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, Follow.NONE));
    }

    private static ChangeSet existing(ChangeSetStatus status, Follow follow) {
        return ChangeSet.createExisting(
                ID, RUN, "demo", "base-0", "digest", "asf/" + ID, "head-1", 1, "https://example.test/pull/1", status,
                null, NOW, follow);
    }

    // ---------------------------------------------------------------- merged and closed

    @Test
    void aMergeIsRecordedInEveryStatusThatIsFollowed() {
        for (var status : List.of(ChangeSetStatus.OPEN, ChangeSetStatus.REVISING, ChangeSetStatus.FAILED)) {
            changeSets.published.clear();
            changeSets.rows.put(ID, existing(status, Follow.NONE));
            host.state = new PullRequestState(false, true, "merge-1", "head-1", "main", "clean", null);

            checkNow();

            assertEquals(ChangeSetStatus.MERGED, changeSets.stored().status(), status.name());
            assertEquals("merge-1", changeSets.stored().follow().mergeCommit());
            var merged = assertInstanceOf(PullRequestMergedEvent.class, changeSets.published.getFirst());
            assertEquals("merge-1", merged.mergeCommit());
            assertNull(merged.mergedBy());
        }
    }

    @Test
    void theHeadOfTheBranchIsStoredInEveryFollowedStatus() {
        for (var status : List.of(ChangeSetStatus.OPEN, ChangeSetStatus.REVISING, ChangeSetStatus.FAILED)) {
            for (var open : List.of(true, false)) {
                changeSets.rows.put(ID, existing(status, Follow.NONE));
                host.state = new PullRequestState(open, false, null, "head-of-a-person", "main", "clean", null);

                checkNow();

                assertEquals("head-of-a-person", changeSets.stored().head(), status + " " + open);
            }
        }
    }

    @Test
    void aClosingIsRecordedInEveryStatusThatIsFollowed() {
        for (var status : List.of(ChangeSetStatus.OPEN, ChangeSetStatus.REVISING, ChangeSetStatus.FAILED)) {
            changeSets.published.clear();
            changeSets.rows.put(ID, existing(status, Follow.NONE));
            host.state = new PullRequestState(false, false, null, "head-1", "main", "clean", null);

            checkNow();

            assertEquals(ChangeSetStatus.CLOSED, changeSets.stored().status(), status.name());
            assertInstanceOf(PullRequestClosedEvent.class, changeSets.published.getFirst());
        }
    }

    @Test
    void nothingHappensAfterAMergeOrAClosing() {
        for (var status : List.of(ChangeSetStatus.MERGED, ChangeSetStatus.CLOSED)) {
            changeSets.rows.put(ID, existing(status, Follow.NONE));
            host.state = new PullRequestState(true, false, null, "head-1", "main", "dirty", null);
            host.reviews = List.of(changes(5, "alice"));

            checkNow();

            assertEquals(status, changeSets.stored().status());
            assertTrue(changeSets.published.isEmpty());
        }
    }

    @Test
    void anOpenPullRequestOfAnotherKindOfChangeSetIsNotLookedAt() {
        for (var status : List.of(ChangeSetStatus.REQUESTED, ChangeSetStatus.EMPTY, ChangeSetStatus.WITHDRAWN)) {
            changeSets.rows.put(ID, existing(status, Follow.NONE));
            host.state = new PullRequestState(false, true, "merge-1", "head-1", "main", "clean", null);

            checkNow();

            assertEquals(status, changeSets.stored().status());
        }
        assertTrue(changeSets.published.isEmpty());
    }

    @Test
    void aMergeIsRecordedWhileTheWorkItemIsNotInReview() {
        inReview = false;
        status = WorkItemStatus.IN_PROGRESS;
        host.state = new PullRequestState(false, true, "merge-1", "head-1", "main", "clean", null);

        checkNow();

        assertEquals(ChangeSetStatus.MERGED, changeSets.stored().status());
    }

    // ---------------------------------------------------------------- commits of people before the merge

    @Test
    void aMergeOfWhatOnlyTheFactoryWroteHoldsNoCommitsOfPeople() {
        assertEquals(false, committedAfterMergeOf("c-factory", Set.of(), FACTORY));
    }

    @Test
    void aMergeWhoseHeadIsOfTheFactoryStillHoldsWhatPeopleCommittedBeforeIt() {
        assertEquals(true, committedAfterMergeOf("c-factory", Set.of("alice"), PERSON, FACTORY));
        // The factory merged what was pushed during its round, which no feedback has made known.
        assertEquals(true, committedAfterMergeOf("c-factory", Set.of(), PERSON, FACTORY));
    }

    @Test
    void aCommitThatAPersonPushedRightBeforeTheMergeIsNoticed() {
        assertEquals(true, committedAfterMergeOf("c-person", Set.of(), FACTORY, PERSON));
        assertTrue(changeSets.stored().follow().authors().isEmpty(), "Who may approve is no longer asked");
    }

    @Test
    void aMergeOfTheBaseBranchIsNoChangeByPeople() {
        workspace.redone.put("c-base", CLEAN);

        assertEquals(false, committedAfterMergeOf("c-base", Set.of(), FACTORY, BASE_MERGED));
        // Also if feedback has made its author known.
        assertEquals(false, committedAfterMergeOf("c-factory", Set.of("alice"), BASE_MERGED, FACTORY));
        assertEquals("c-base: c-factory base-1 merge-base-1", workspace.redoneMerges.getFirst());
    }

    @Test
    void aConflictThatAPersonResolvedAndThatKeepsTheChangeIsNoChangeByPeople() {
        workspace.redone.put("c-base", resolved("of the base", "of the factory"));

        assertEquals(false, committedAfterMergeOf("c-base", Set.of(), FACTORY, BASE_MERGED));
    }

    @Test
    void aConflictThatAPersonResolvedByRewritingTheChangeIsAChangeByPeople() {
        workspace.redone.put("c-base", resolved("of a person"));

        assertEquals(true, committedAfterMergeOf("c-base", Set.of(), FACTORY, BASE_MERGED));
    }

    @Test
    void anEditInAMergeWithoutAConflictIsAChangeByPeople() {
        workspace.redone.put("c-base", new RedoneMerge(false, List.of()));

        assertEquals(true, committedAfterMergeOf("c-base", Set.of(), FACTORY, BASE_MERGED));
    }

    @Test
    void everyMergeOfAPersonIsCompared() {
        workspace.redone.put("c-base", CLEAN);
        workspace.redone.put("c-again", new RedoneMerge(false, List.of()));
        var again = new Commit("c-again", "bob", "Bob", "bob", "Bob", List.of("c-base", "base-2"));

        assertEquals(true, committedAfterMergeOf("c-again", Set.of(), FACTORY, BASE_MERGED, again));
        assertEquals(2, workspace.redoneMerges.size());
    }

    @Test
    void theOrderOfTheParentsDoesNotMatter() {
        workspace.redone.put("c-base", CLEAN);
        var turned = new Commit("c-base", "alice", "Alice", "alice", "Alice", List.of("base-1", "c-factory"));

        assertEquals(false, committedAfterMergeOf("c-base", Set.of(), FACTORY, turned));
        assertEquals("c-base: c-factory base-1 merge-base-1", workspace.redoneMerges.getFirst());
    }

    @Test
    void aMergeOfTheFactoryIsNotCompared() {
        var ofFactory = new Commit("c-factory", null, "asf[bot]", null, "asf[bot]", List.of("c-0", "base-1"));

        assertEquals(false, committedAfterMergeOf("c-factory", Set.of(), ofFactory));
        assertTrue(workspace.redoneMerges.isEmpty());
    }

    @Test
    void aCommitOfAPersonDecidesWithoutAComparison() {
        assertEquals(true, committedAfterMergeOf("c-base", Set.of(), FACTORY, PERSON, BASE_MERGED));
        assertTrue(workspace.redoneMerges.isEmpty());
    }

    @Test
    void aMergeIsRecordedAndItStaysUnknownWhoCommittedIfAMergeCommitCannotBeCompared() {
        // The workspace fails.
        assertNull(committedAfterMergeOf("c-base", Set.of(), FACTORY, BASE_MERGED));
        assertEquals(1, workspace.redoneMerges.size());
        assertInstanceOf(PullRequestMergedEvent.class, changeSets.published.getFirst());

        // The platform does not tell where the two parted.
        workspace.redone.put("c-base", CLEAN);
        host.mergeBaseUnavailable = new IllegalStateException("GitHub did not answer");
        assertNull(committedAfterMergeOf("c-base", Set.of(), FACTORY, BASE_MERGED));
        host.mergeBaseUnavailable = null;

        // It merges no base branch: both parents or none are of the pull request, or there are three.
        for (var parents : List.of(
                List.of("c-factory", "c-other"), List.of("base-1", "base-2"), List.of("c-factory", "base-1", "base-2"))) {
            var strange = new Commit("c-base", "alice", "Alice", "alice", "Alice", parents);
            var other = new Commit("c-other", "bob", "Bob", "bob", "Bob", List.of("c-factory", "base-1"));
            workspace.redone.put("c-other", CLEAN);
            assertNull(committedAfterMergeOf("c-base", Set.of(), FACTORY, other, strange), parents.toString());
        }
    }

    @Test
    void aMergeIsRecordedAndItStaysUnknownWhoCommittedIfTheCommitsCannotBeRead() {
        host.commitsUnavailable = new IllegalStateException("GitHub did not answer");

        assertNull(committedAfterMergeOf("c-person", Set.of(), FACTORY, PERSON));

        assertInstanceOf(PullRequestMergedEvent.class, changeSets.published.getFirst());
        // A merged pull request is not followed, so nobody asks again.
        host.commitsUnavailable = null;
        checkNow();
        assertNull(changeSets.stored().follow().peopleCommitted());
    }

    private static final Commit FACTORY = new Commit("c-factory", null, "asf[bot]", null, "asf[bot]");
    private static final Commit PERSON = new Commit("c-person", "alice", "Alice", "alice", "Alice");
    private static final Commit BASE_MERGED = new Commit("c-base", "alice", "Alice", "web-flow", "GitHub", List.of("c-factory", "base-1"));
    private static final RedoneMerge CLEAN = new RedoneMerge(true, List.of());

    /** A merge with one conflict, which a person resolved with these lines. */
    private static RedoneMerge resolved(String... lines) {
        var conflict = new Conflict(List.of("of the factory"), List.of("before"), List.of("of the base"));
        return new RedoneMerge(true, List.of(new ResolvedFile("src/A.java", List.of(conflict), List.of(lines))));
    }

    private Boolean committedAfterMergeOf(String head, Set<String> authors, Commit... commits) {
        var known = new Follow(
                null, null, false, authors, Set.of("c-factory"), 0, null, null, null, null, null, null, List.of(), null, null);
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, known));
        host.state = new PullRequestState(false, true, "merge-1", head, "main", "clean", null);
        host.commits = List.of(commits);

        checkNow();

        assertEquals(ChangeSetStatus.MERGED, changeSets.stored().status());
        return changeSets.stored().follow().peopleCommitted();
    }

    // ---------------------------------------------------------------- feedback

    @Test
    void aRequestForChangesFromSomeoneWhoMayWriteReturnsTheReview() {
        host.reviews = List.of(new Review(
                11, "alice", "CHANGES_REQUESTED", "Please rename it.",
                List.of(new ReviewComment("src/A.java", 12, "Not this name"))));

        checkNow();

        var stored = changeSets.stored();
        assertEquals(ChangeSetStatus.REVISING, stored.status());
        assertEquals(11, stored.follow().lastReviewId());
        var event = assertInstanceOf(PullRequestFeedbackEvent.class, changeSets.published.getFirst());
        assertEquals(List.of(FeedbackKind.REVIEW), event.kinds());
        assertFalse(event.countsAsRound());
        assertEquals(RUN, event.runId());
        assertTrue(event.text().contains("Review by @alice"), event.text());
        assertTrue(event.text().contains("Please rename it."));
        assertTrue(event.text().contains("`src/A.java` line 12"));
        assertEquals(List.of(event.feedbackId().toString()), imported);
        assertEquals(Patch.of("diff of the branch".getBytes()), importedChanges.getFirst().patch());
        assertEquals(1, stored.follow().feedback().size());
    }

    @Test
    void failedChecksReturnTogetherAndCountAsOneRound() {
        host.checks = List.of(
                new Check("build", true, true, "2 tests failed", "line 1\nFAILED"),
                new Check("lint", true, false, null, null),
                new Check("test", true, true, null, "boom"));

        checkNow();

        var event = assertInstanceOf(PullRequestFeedbackEvent.class, changeSets.published.getFirst());
        assertEquals(List.of(FeedbackKind.CHECKS), event.kinds());
        assertTrue(event.countsAsRound());
        assertTrue(event.text().contains("Output of check `build`"));
        assertTrue(event.text().contains("Output of check `test`"));
        assertFalse(event.text().contains("lint"));
        assertTrue(event.text().contains("FAILED"));
        assertEquals("head-1", changeSets.stored().follow().lastChecksHead());
    }

    @Test
    void aConflictReturnsTheFilesAndCountsNoRound() {
        host.state = new PullRequestState(true, false, null, "head-1", "main", "dirty", null);
        host.branchHeads.put("main", "base-2");
        workspace.imported = new ImportedChange("base-2", Patch.of("diff".getBytes()), true, List.of("src/A.java", "pom.xml"));

        checkNow();

        var event = assertInstanceOf(PullRequestFeedbackEvent.class, changeSets.published.getFirst());
        assertEquals(List.of(FeedbackKind.CONFLICT), event.kinds());
        assertFalse(event.countsAsRound());
        assertTrue(event.text().contains("`src/A.java`") && event.text().contains("`pom.xml`"));
        assertEquals("base-2", changeSets.stored().follow().lastConflictBase());
        assertTrue(changeSets.stored().follow().importedConflict());
        assertEquals("base-2", changeSets.stored().follow().importedBase());
        assertTrue(workspace.imports.getFirst().endsWith("true"));
        assertTrue(importedChanges.getFirst().threeWay());
    }

    @Test
    void allKindsTogetherAreOneRoundThatAReviewDoesNotCount() {
        host.state = new PullRequestState(true, false, null, "head-1", "main", "dirty", null);
        host.reviews = List.of(changes(11, "alice"));
        host.checks = List.of(new Check("build", true, true, null, "boom"));
        workspace.imported = new ImportedChange("base-1", Patch.of("diff".getBytes()), true, List.of("A.java"));

        checkNow();

        var event = assertInstanceOf(PullRequestFeedbackEvent.class, changeSets.published.getFirst());
        assertEquals(List.of(FeedbackKind.REVIEW, FeedbackKind.CHECKS, FeedbackKind.CONFLICT), event.kinds());
        assertFalse(event.countsAsRound());
        assertTrue(event.text().indexOf("Review by") < event.text().indexOf("Output of check"));
        assertTrue(event.text().indexOf("Output of check") < event.text().indexOf("Files in conflict"));
        assertEquals(1, changeSets.published.size());
        assertEquals(1, imported.size());
    }

    @Test
    void feedbackIsNotCollectedWhileTheChangeSetIsBeingRevised() {
        changeSets.rows.put(ID, existing(ChangeSetStatus.REVISING, Follow.NONE));
        host.reviews = List.of(changes(11, "alice"));
        host.checks = List.of(new Check("build", true, true, null, "boom"));

        checkNow();

        assertEquals(ChangeSetStatus.REVISING, changeSets.stored().status());
        assertTrue(changeSets.published.isEmpty());
        assertTrue(imported.isEmpty());
    }

    @Test
    void feedbackIsNotCollectedWhileTheWorkItemIsNotInReview() {
        inReview = false;
        status = WorkItemStatus.DELIVERING;
        host.reviews = List.of(changes(11, "alice"));

        checkNow();

        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
        assertTrue(changeSets.published.isEmpty());
        assertEquals(NOW, changeSets.stored().follow().checkedAt());
    }

    @Test
    void feedbackIsCollectedWhileTheWorkItemIsPausedInReview() {
        // The flag stays set in a pause, and the workflow decides what the pause means.
        status = WorkItemStatus.PAUSED;
        host.reviews = List.of(changes(11, "alice"));

        checkNow();

        assertEquals(ChangeSetStatus.REVISING, changeSets.stored().status());
    }

    @Test
    void reviewsThatDoNotCountAreIgnored() {
        host.writers.remove("alice");
        host.writers.add("bob");
        host.reviews = List.of(
                changes(1, "alice"),
                new Review(2, "bob", "APPROVED", "ok", List.of()),
                new Review(3, "bob", "COMMENTED", "hm", List.of()),
                changes(4, "asf[bot]"));
        host.writers.add("asf[bot]");

        checkNow();

        assertTrue(changeSets.published.isEmpty());
        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
    }

    @Test
    void aRequestThatTheReviewerWithdrewIsIgnored() {
        host.reviews = List.of(changes(1, "alice"), new Review(2, "alice", "APPROVED", "now fine", List.of()));

        checkNow();

        assertTrue(changeSets.published.isEmpty());
    }

    @Test
    void thePermissionOfAReviewerIsAskedOnceAndReviewsReturnOnce() {
        host.reviews = List.of(changes(1, "alice"), changes(2, "alice"));

        checkNow();

        assertEquals(List.of("alice"), host.permissionLookups);
        assertEquals(2, changeSets.stored().follow().lastReviewId());
        // The same reviews are still there at the next check.
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, changeSets.stored().follow()));
        changeSets.published.clear();

        checkNow();

        assertTrue(changeSets.published.isEmpty());
    }

    @Test
    void checksThatStillRunAreNotReturned() {
        host.checks = List.of(new Check("build", true, true, null, "boom"), new Check("test", false, false, null, null));

        checkNow();

        assertTrue(changeSets.published.isEmpty());
    }

    @Test
    void aHeadIsReturnedOnce() {
        host.checks = List.of(new Check("build", true, true, null, "boom"));
        checkNow();
        assertEquals(1, changeSets.published.size());
        // The round has not pushed yet, the change set is open again for another look at the same head.
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, changeSets.stored().follow()));

        checkNow();

        assertEquals(1, changeSets.published.size());
    }

    @Test
    void aNewHeadWithFailedChecksIsReturnedAgain() {
        host.checks = List.of(new Check("build", true, true, null, "boom"));
        checkNow();
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, changeSets.stored().follow()));
        host.state = new PullRequestState(true, false, null, "head-2", "main", "clean", null);

        checkNow();

        assertEquals(2, changeSets.published.size());
    }

    @Test
    void onlyTheListedChecksCount() {
        target = new DeliveryTarget("acme/demo", "main", List.of("build"));
        host.checks = List.of(new Check("build", true, false, null, null), new Check("coverage", true, true, null, "low"));
        handler();

        checkNow();

        assertTrue(changeSets.published.isEmpty());

        host.checks = List.of(new Check("build", true, true, null, "boom"), new Check("coverage", true, true, null, "low"));
        checkNow();

        var event = assertInstanceOf(PullRequestFeedbackEvent.class, changeSets.published.getFirst());
        assertTrue(event.text().contains("`build`"));
        assertFalse(event.text().contains("coverage"));
    }

    @Test
    void checksOfAPassingHeadAreNotFeedback() {
        host.checks = List.of(new Check("build", true, false, null, null));

        checkNow();

        assertTrue(changeSets.published.isEmpty());
    }

    @Test
    void anUnknownMergeabilityDecidesNothingAboutConflicts() {
        host.state = new PullRequestState(true, false, null, "head-1", "main", "unknown", null);

        checkNow();

        assertTrue(changeSets.published.isEmpty());
        assertTrue(workspace.imports.isEmpty());
    }

    @Test
    void aConflictThatWasReturnedForTheSameBaseIsNotReturnedAgain() {
        host.state = new PullRequestState(true, false, null, "head-1", "main", "dirty", null);
        host.branchHeads.put("main", "base-2");
        checkNow();
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, changeSets.stored().follow()));
        changeSets.published.clear();

        checkNow();

        assertTrue(changeSets.published.isEmpty());

        host.branchHeads.put("main", "base-3");
        checkNow();

        assertEquals(1, changeSets.published.size());
    }

    @Test
    void twoChecksInARowReturnEachPieceOfFeedbackOnce() {
        host.reviews = List.of(changes(1, "alice"));
        checkNow();
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, changeSets.stored().follow()));
        host.reviews = List.of(changes(1, "alice"), changes(2, "alice"));

        checkNow();
        checkNow();

        assertEquals(2, changeSets.published.size());
        assertEquals(2, imported.size());
    }

    @Test
    void anImportThatHappensForAChangeSetThatIsNotOpenAnymoreIsNotKept() {
        // Cancelled between the look at the work item and the update.
        host.reviews = List.of(changes(1, "alice"));
        changeSets.beforeUpdate = () -> changeSets.rows.put(ID, existing(ChangeSetStatus.WITHDRAWN, Follow.NONE));

        checkNow();

        assertTrue(imported.isEmpty());
        assertEquals(ChangeSetStatus.WITHDRAWN, changeSets.stored().status());
    }

    @Test
    void errorsOfThePlatformChangeNothing() {
        host.reviews = List.of(changes(1, "alice"));
        for (var failure : List.<RuntimeException>of(
                new IllegalStateException("GitHub did not answer"), new IllegalArgumentException("rate limit"))) {
            host.unavailable = failure;

            checkNow();

            assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
            assertTrue(changeSets.published.isEmpty());
        }
    }

    @Test
    void aFailureToImportTheBranchChangesNothing() {
        host.reviews = List.of(changes(1, "alice"));
        workspace.transientFailure = true;

        checkNow();

        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
        assertTrue(changeSets.published.isEmpty());
        assertTrue(imported.isEmpty());
    }

    // ---------------------------------------------------------------- authors

    @Test
    void theAuthorsAreThoseOfTheCommitsThatPeoplePushed() {
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, Follow.NONE.withFactoryCommits(List.of("c-factory"))));
        host.commits = List.of(
                new Commit("c-factory", null, "asf[bot]", null, "asf[bot]"),
                new Commit("c-1", "alice", "Alice", "alice", "Alice"),
                new Commit("c-2", "bob", "Bob", "web-flow", "GitHub"),
                new Commit("c-3", null, "Carol Unlinked", null, "Carol Unlinked"));
        host.reviews = List.of(changes(1, "alice"));

        checkNow();

        assertEquals(Set.of("alice", "bob", "Carol Unlinked"), changeSets.stored().follow().authors());
    }

    @Test
    void onlyTheFactoryAsAuthorMeansNoAuthors() {
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, Follow.NONE.withFactoryCommits(List.of("c-factory"))));
        host.commits = List.of(new Commit("c-factory", null, "asf[bot]", null, "asf[bot]"));
        host.reviews = List.of(changes(1, "alice"));

        checkNow();

        assertTrue(changeSets.stored().follow().authors().isEmpty());
    }

    // ---------------------------------------------------------------- text

    @Test
    void theTextIsCutAtItsLimit() {
        handlerWithLimit(300);
        host.reviews = List.of(
                new Review(1, "alice", "CHANGES_REQUESTED", "x".repeat(150), List.of()),
                new Review(2, "alice", "CHANGES_REQUESTED", "y".repeat(150), List.of()));

        checkNow();

        var event = assertInstanceOf(PullRequestFeedbackEvent.class, changeSets.published.getFirst());
        assertTrue(event.text().length() <= 300 + 120, event.text().length() + " characters");
        assertTrue(event.text().contains("was cut at 300 characters"));
        assertTrue(event.text().contains("x".repeat(150)));
        assertFalse(event.text().contains("yyyy"));
    }

    // ---------------------------------------------------------------- helpers

    private static Review changes(long id, String login) {
        return new Review(id, login, "CHANGES_REQUESTED", "Change it " + id, List.of());
    }

    private final class WorkItems implements WorkItemApi {

        @Override
        public Optional<WorkItemView> find(WorkItemId id) {
            return Optional.of(new WorkItemView(
                    id, "demo", "default", "Add an endpoint", status, "test", null, List.of(), 0,
                    new WorkflowRef("simple", "1.1.0"), "requester", false, inReview));
        }

        @Override
        public boolean enterStage(WorkItemId id, String stage, RunId runId, RunId after) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean rework(WorkItemId id, String stage, RunId runId, RunId after) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean awaitApproval(WorkItemId id, RunId runId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean awaitDelivery(WorkItemId id, RunId runId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean requestChanges(WorkItemId id, String stage, RunId runId, RunId after, String comment) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void complete(WorkItemId id, RunId runId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void block(WorkItemId id, RunId runId, String reason, List<String> roundsUsedBy) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean inReview(WorkItemId id, RunId runId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean revise(
                WorkItemId id,
                String stage,
                RunId runId,
                RunId after,
                WorkItemView.Clarification.Kind kind,
                String text,
                boolean countsAsRound) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void blockInReview(
                WorkItemId id,
                RunId after,
                String stage,
                String reason,
                WorkItemView.Clarification.Kind kind,
                String text,
                List<String> roundsUsedBy) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void merged(WorkItemId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void closed(WorkItemId id, String reason) {
            throw new UnsupportedOperationException();
        }
    }

    private final class Runs implements RunApi {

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
            imported.add(importId.toString());
            importedChanges.add(change);
        }

        @Override
        public Optional<CodeChange> changes(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }
    }

    // ---------------------------------------------------------------- merging without a person

    /** A project that allows it, a repository with one named check that passed, and an untouched branch. */
    private void mayMerge() {
        automaticMerge = new ProjectView.AutomaticMerge(0, 100);
        target = new DeliveryTarget("acme/demo", "main", List.of("test"));
        changeSets.rows.put(ID, existing(ChangeSetStatus.OPEN, Follow.NONE.withDeliveredHead("head-1")));
        buildOfHead("head-1", 1, jobOf("success"));
    }

    private MergeState.Outlook outlook() {
        return changeSets.stored().merging().outlook();
    }

    private List<String> codes() {
        return outlook().holds().stream().map(MergeHold::code).toList();
    }

    @Test
    void mergesWhatNothingIsAgainstAtTheDeliveredHeadAndRecordsItAsTheFactorys() {
        mayMerge();
        host.whileMerging = () -> {
            // The grounds are stored before the request goes out.
            var grounds = changeSets.stored().merging().grounds();
            assertEquals("head-1", grounds.head());
            assertEquals(List.of("test"), grounds.checks());
        };

        checkNow();

        assertEquals(List.of("head-1 merge Add an endpoint (#1) | ASF-Work-Item: " + ID), host.merges);
        assertEquals(ChangeSetStatus.MERGED, changeSets.stored().status());
        assertEquals(true, changeSets.stored().merging().automatic());
        assertEquals(false, changeSets.stored().follow().peopleCommitted());
        var merged = assertInstanceOf(PullRequestMergedEvent.class, changeSets.published.getFirst());
        assertTrue(merged.automatic());
        assertEquals("merge-9", merged.mergeCommit());
        assertEquals(0, merged.grounds().tier());
        assertEquals("1.0.0", merged.grounds().policyVersion());
        assertEquals(MergeState.Standing.MERGED, outlook().standing());
    }

    @Test
    void asksNothingOfThePlatformWhereThePeopleMergeEverything() {
        mayMerge();
        automaticMerge = null;

        checkNow();

        assertTrue(host.merges.isEmpty());
        assertNull(outlook());
    }

    @Test
    void holdsWithTheReasonsOfBothSidesAndWaitsWhereOnlyAChecksIsMissing() {
        mayMerge();
        decision = new MergeDecision(List.of(new MergeReason("FINDINGS", "1 finding is open")), 0, "1.0.0");
        host.reviews = List.of(new Review(5, "alice", "COMMENTED", "hm", List.of()));

        checkNow();

        assertEquals(MergeState.Standing.HELD, outlook().standing());
        assertEquals(List.of("PEOPLE_REVIEWED", "FINDINGS"), codes());

        decision = new MergeDecision(List.of(), 0, "1.0.0");
        host.reviews = new ArrayList<>();
        buildOfHead("head-1", 1, jobOf(null));
        checkNow();

        assertEquals(MergeState.Standing.WAITING, outlook().standing());
        assertEquals(List.of("CHECK_WAITING"), codes());
        assertTrue(host.merges.isEmpty());
        assertTrue(changeSets.published.isEmpty(), "The outlook is no event");
    }

    @Test
    void feedbackGoesFirstAndAPausedWorkItemIsLeftAlone() {
        mayMerge();
        host.reviews = List.of(changes(5, "alice"));
        checkNow();
        assertEquals(ChangeSetStatus.REVISING, changeSets.stored().status());

        mayMerge();
        host.reviews = new ArrayList<>();
        inReview = false;
        checkNow();

        assertTrue(host.merges.isEmpty());
    }

    @Test
    void aHeadThatMovedIsNotMergedAndWaitsForAPerson() {
        mayMerge();
        host.state = new PullRequestState(true, false, null, "head-2", "main", "clean", null);
        buildOfHead("head-2", 1, jobOf("success"));

        checkNow();

        assertTrue(host.merges.isEmpty());
        assertEquals(List.of("HEAD_MOVED"), codes());

        mayMerge();
        host.state = new PullRequestState(true, false, null, "head-1", "main", "clean", null);
        host.mergeAnswer = new MergeAnswer.HeadMoved();
        checkNow();

        assertEquals(List.of("HEAD_MOVED"), codes());
        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
    }

    @Test
    void aRefusalIsAskedAboutAgainOnlyAfterAnHourOrOnceSomethingChanged() {
        mayMerge();
        host.mergeAnswer = new MergeAnswer.Refused("A required status check is expected");

        checkNow();
        checkNow();

        assertEquals(1, host.merges.size());
        assertEquals(MergeState.Standing.HELD, outlook().standing());
        assertEquals("A required status check is expected", outlook().holds().getFirst().detail());

        clock.now = NOW.plus(Duration.ofHours(1));
        checkNow();
        assertEquals(2, host.merges.size());

        host.state = new PullRequestState(true, false, null, "head-1", "main", "blocked", null);
        checkNow();
        assertEquals(3, host.merges.size());
        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
    }

    @Test
    void aLostAnswerIsFoundByTheNextLookAsAMergeOfTheFactory() {
        mayMerge();
        host.mergeFails = new IllegalStateException("no answer");

        checkNow();

        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
        host.state = new PullRequestState(false, true, "merge-9", "head-1", "main", "clean", host.ownLogin());
        checkNow();

        var merged = assertInstanceOf(PullRequestMergedEvent.class, changeSets.published.getFirst());
        assertTrue(merged.automatic());
        assertEquals("head-1", merged.grounds().head());
        assertEquals(1, changeSets.published.size());
    }

    @Test
    void aMergeByAPersonWhoWasFasterIsNotAutomatic() {
        mayMerge();
        host.mergeFails = new IllegalStateException("405");
        checkNow();
        host.state = new PullRequestState(false, true, "merge-2", "head-1", "main", "clean", "alice");

        checkNow();

        var merged = assertInstanceOf(PullRequestMergedEvent.class, changeSets.published.getFirst());
        assertFalse(merged.automatic());
        assertNull(merged.grounds());
        assertNull(outlook());
    }

    @Test
    void aFailureOfGovernanceMergesNothing() {
        mayMerge();
        governanceFails = new IllegalStateException("The switch cannot be read");

        checkNow();

        assertTrue(host.merges.isEmpty());
        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
    }

    // ---------------------------------------------------------------- flaky and broken builds

    private void repeatingRepository() {
        target = new DeliveryTarget("acme/demo", "main", List.of(), false, true);
    }

    private void buildOfHead(String head, int attempt, Check... checks) {
        host.checksOf.put(head, List.of(checks));
        host.buildsOf.put(head, List.of(new Build(70, 7, attempt, List.of(checks).stream().allMatch(Check::completed))));
    }

    private static Check jobOf(String conclusion) {
        return new Check("test", conclusion != null, "failure".equals(conclusion), null, "boom", conclusion, 7, null);
    }

    @Test
    void aFlakyFailureReturnsNothingAndCountsNoRound() {
        repeatingRepository();
        buildOfHead("head-1", 1, jobOf("failure"));
        checkNow();
        buildOfHead("head-1", 2, jobOf("success"));
        checkNow();

        assertEquals(List.of(70L), host.reruns);
        assertTrue(imported.isEmpty());
        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
        assertTrue(changeSets.stored().follow().feedback().isEmpty());
    }

    @Test
    void aFailureThatRepeatsReturnsAndSaysSo() {
        repeatingRepository();
        buildOfHead("head-1", 1, jobOf("failure"));
        checkNow();
        assertTrue(imported.isEmpty());
        buildOfHead("head-1", 2, jobOf("failure"));
        checkNow();

        var returned = changeSets.stored().follow().feedback().getFirst();
        assertTrue(returned.countsAsRound());
        assertTrue(returned.text().contains("It failed again when it was repeated."), returned.text());
    }

    @Test
    void aReviewDoesNotWaitForARepetition() {
        repeatingRepository();
        buildOfHead("head-1", 1, jobOf("failure"));
        host.reviews = List.of(new Review(5, "alice", "CHANGES_REQUESTED", "rename it", List.of()));
        checkNow();

        var returned = changeSets.stored().follow().feedback().getFirst();
        assertEquals(List.of(FeedbackKind.REVIEW), returned.kinds());
        assertNull(changeSets.stored().follow().lastChecksHead());
    }

    @Test
    void afterAPushDuringTheRepetitionTheNewHeadCounts() {
        repeatingRepository();
        buildOfHead("head-1", 1, jobOf("failure"));
        checkNow();
        host.state = new PullRequestState(true, false, null, "head-2", "main", "clean", null);
        buildOfHead("head-2", 1, jobOf("success"));
        checkNow();

        assertTrue(imported.isEmpty());
        assertEquals(1, host.reruns.size());
    }
}
