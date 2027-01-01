package dev.asf.changedelivery.core.application;

import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.FactoryAddress;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.application.deliverchange.DeliverChangeCommand;
import dev.asf.changedelivery.core.application.deliverchange.DeliverChangeCommandHandler;
import dev.asf.changedelivery.core.application.findauthors.FindAuthorsQuery;
import dev.asf.changedelivery.core.application.findauthors.FindAuthorsQueryHandler;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommand;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommandHandler;
import dev.asf.changedelivery.core.ReviewPosting;
import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestOpenedEvent;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.model.Follow;
import dev.asf.changedelivery.core.domain.port.SourceHost.Commit;
import dev.asf.governance.api.GateRecord;
import dev.asf.governance.api.GateRecords;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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

/** The delivery of a round: it goes on top of the branch of the open pull request. */
class UpdatePullRequestTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 7));
    private static final RunId FIRST = new RunId(new UUID(0, 1));
    private static final RunId ROUND = new RunId(new UUID(0, 2));
    private static final Instant ROUND_AT = Instant.parse("2026-01-02T03:04:05Z");
    private static final Instant LATER = Instant.parse("2026-01-02T05:00:00Z");
    private static final CodeChange CHANGE = new CodeChange("merge-base-1", Patch.of("diff --git a/A b/A\n+x\n".getBytes()));

    private final InMemoryChangeSets changeSets = new InMemoryChangeSets(ID);
    private final FakeHost host = new FakeHost();
    private final FakeWorkspace workspace = new FakeWorkspace();
    private Optional<CodeChange> change = Optional.of(CHANGE);
    private Optional<GateRecord> gates = Optional.empty();
    private Instant now = ROUND_AT;
    private WorkItemStatus status = WorkItemStatus.DELIVERING;
    private DeliverChangeCommandHandler deliver;

    @BeforeEach
    void handlers() {
        var results = DeliverChangeTest.results(
                () -> new StageResults.Results(
                        change, List.of(new StageOutput("implement", "coder", "Changed it", false)), Optional.empty()),
                List::of);
        GateRecords records = _ -> gates;
        var items = new DeliverChangeTest.WorkItems(() -> status);
        deliver = new DeliverChangeCommandHandler(
                changeSets,
                _ -> Optional.of(new DeliveryTarget("acme/demo", "main")),
                items,
                results,
                records, _ -> List.of(),
                host,
                workspace,
                new Clock() {
                    @Override
                    public java.time.ZoneId getZone() {
                        return ZoneOffset.UTC;
                    }

                    @Override
                    public Clock withZone(java.time.ZoneId zone) {
                        return this;
                    }

                    @Override
                    public Instant instant() {
                        return now;
                    }
                },
                new FactoryAddress(null, false), new ReviewPosting(new InMemoryReviews(), _ -> Optional.empty(), null, null, null, host), NoMerges.INSTANCE);
    }

    private void revising(Follow follow, ChangeSetStatus status) {
        changeSets.rows.put(
                ID,
                ChangeSet.createExisting(
                        ID, FIRST, "demo", "base-0", "digest", "asf/" + ID, "head-1", 1, "https://example.test/pull/1",
                        status, null, Instant.EPOCH, follow));
    }

    private static Follow imported(boolean conflict) {
        return new Follow(
                "head-1", "merge-base-1", conflict, Set.of(), Set.of("head-1"), 0, null, null, null, null, null, null,
                List.of(), null, null);
    }

    private void deliverRound() {
        assertTrue(deliver.handle(new DeliverChangeCommand(ID, ROUND)).isSuccess());
    }

    @Test
    void aRoundAddsOneCommitOnTopOfTheImportedHeadAndRecordsTheOpenPullRequestAgain() {
        revising(imported(false), ChangeSetStatus.REVISING);

        deliverRound();

        var update = workspace.updates.getFirst();
        assertEquals("merge-base-1", update.baseCommit());
        assertEquals(CHANGE.patch(), update.patch());
        assertEquals("head-1", update.importedHead());
        assertNull(update.extraParent());
        assertTrue(update.message().contains("ASF-Run: " + ROUND));
        assertTrue(update.message().contains("ASF-Work-Item: " + ID));
        var stored = changeSets.stored();
        assertEquals(ChangeSetStatus.OPEN, stored.status());
        assertEquals("update-1", stored.commit());
        assertTrue(stored.follow().factoryCommits().contains("update-1"));
        assertEquals(ROUND, stored.runId());
        var opened = assertInstanceOf(PullRequestOpenedEvent.class, changeSets.published.getFirst());
        assertEquals(ROUND, opened.runId());
        assertEquals(1, opened.number());
        // The pull request that exists shows it: no second one.
        assertEquals(0, host.opened);
        assertTrue(workspace.patches.isEmpty());
    }

    @Test
    void theCommitOfARoundIsTheSameEachTimeItIsBuilt() {
        revising(imported(false), ChangeSetStatus.REVISING);
        deliverRound();
        // A crash after the push: the event comes again, much later, and the round is built again.
        var stored = changeSets.stored();
        changeSets.rows.put(
                ID,
                ChangeSet.createExisting(
                        ID, stored.runId(), "demo", "base-0", "digest", "asf/" + ID, "head-1", 1,
                        "https://example.test/pull/1", ChangeSetStatus.REVISING, null, Instant.EPOCH, stored.follow()));
        now = LATER;
        deliverRound();

        var first = workspace.updates.get(0);
        var second = workspace.updates.get(1);
        assertEquals(first.date(), second.date());
        assertEquals(first.message(), second.message());
        assertEquals(first.patch(), second.patch());
        assertEquals(ROUND_AT, first.date());
    }

    @Test
    void aConflictRoundMergesTheBaseBranchIntoTheBranch() {
        revising(imported(true), ChangeSetStatus.REVISING);

        deliverRound();

        assertEquals("merge-base-1", workspace.updates.getFirst().extraParent());
    }

    @Test
    void aChangeWithAnotherBaseThanTheImportedOneAddsNoParent() {
        revising(imported(true), ChangeSetStatus.REVISING);
        change = Optional.of(new CodeChange("another-base", Patch.of("diff".getBytes())));

        deliverRound();

        assertNull(workspace.updates.getFirst().extraParent());
    }

    @Test
    void aRepeatedRequestForTheSameRunRecordsTheOutcomeAgainWithoutPushing() {
        revising(imported(false), ChangeSetStatus.REVISING);
        deliverRound();
        deliverRound();

        assertEquals(1, workspace.updates.size());
        assertEquals(2, changeSets.published.size());
    }

    @Test
    void aRefusedMergeOrConflictMarkersBlockTheDelivery() {
        revising(imported(false), ChangeSetStatus.REVISING);
        workspace.refuseUpdate = "Conflict markers in A.java";

        deliverRound();

        var stored = changeSets.stored();
        assertEquals(ChangeSetStatus.FAILED, stored.status());
        assertEquals("Conflict markers in A.java", stored.reason());
        assertInstanceOf(DeliveryFailedEvent.class, changeSets.published.getFirst());
        assertEquals("head-1", stored.commit());
    }

    @Test
    void aRetryDeliversOncePeopleFixedTheBranch() {
        revising(imported(false), ChangeSetStatus.REVISING);
        workspace.refuseUpdate = "Merge conflict in A.java";
        deliverRound();
        assertEquals(ChangeSetStatus.FAILED, changeSets.stored().status());
        workspace.refuseUpdate = null;

        deliverRound();

        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
        assertNull(changeSets.stored().reason());
        assertEquals(2, changeSets.published.size());
        assertEquals(1, changeSets.count());
    }

    @Test
    void theDigestOfTheApprovedChangeStillApplies() {
        revising(imported(false), ChangeSetStatus.REVISING);
        gates = Optional.of(approved("0".repeat(64)));

        deliverRound();

        assertEquals(ChangeSetStatus.FAILED, changeSets.stored().status());
        assertTrue(changeSets.stored().reason().contains("approved"));
        assertTrue(workspace.updates.isEmpty());
    }

    @Test
    void theApprovedDigestPasses() {
        revising(imported(false), ChangeSetStatus.REVISING);
        gates = Optional.of(approved(CHANGE.digest()));

        deliverRound();

        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
    }

    @Test
    void aMergedOrClosedPullRequestIsNotUpdated() {
        for (var finished : List.of(ChangeSetStatus.MERGED, ChangeSetStatus.CLOSED, ChangeSetStatus.WITHDRAWN)) {
            revising(imported(false), finished);

            deliverRound();

            assertEquals(finished, changeSets.stored().status());
        }
        assertTrue(workspace.updates.isEmpty());
        assertTrue(changeSets.published.isEmpty());
    }

    @Test
    void aMergeInTheMeantimeKeepsTheUpdateFromBeingRecorded() {
        revising(imported(false), ChangeSetStatus.REVISING);
        workspace.beforeUpdating = () -> revising(imported(false), ChangeSetStatus.MERGED);

        deliverRound();

        assertEquals(ChangeSetStatus.MERGED, changeSets.stored().status());
        assertTrue(changeSets.published.isEmpty());
    }

    @Test
    void aRoundWithoutAnyChangeIsRefused() {
        revising(imported(false), ChangeSetStatus.REVISING);
        change = Optional.of(new CodeChange("merge-base-1", Patch.of("  \n".getBytes())));

        deliverRound();

        assertEquals(ChangeSetStatus.FAILED, changeSets.stored().status());
    }

    // ---------------------------------------------------------------- withdrawing

    @Test
    void cancellingKeepsABranchThatHoldsCommitsOfPeople() {
        revising(imported(false), ChangeSetStatus.OPEN);
        host.commits = List.of(
                new Commit("head-1", null, "asf[bot]", null, "asf[bot]"),
                new Commit("people-1", "alice", "Alice", "alice", "Alice"));

        new WithdrawChangeSetCommandHandler(changeSets, _ -> Optional.of(new DeliveryTarget("acme/demo", "main")), host, new InMemoryReviews())
                .handle(new WithdrawChangeSetCommand(ID));

        assertEquals(ChangeSetStatus.WITHDRAWN, changeSets.stored().status());
        assertEquals(List.of(false), host.deletedBranch);
    }

    @Test
    void cancellingDeletesABranchThatOnlyTheFactoryWrote() {
        revising(imported(false), ChangeSetStatus.OPEN);
        host.commits = List.of(new Commit("head-1", null, "asf[bot]", null, "asf[bot]"));

        new WithdrawChangeSetCommandHandler(changeSets, _ -> Optional.of(new DeliveryTarget("acme/demo", "main")), host, new InMemoryReviews())
                .handle(new WithdrawChangeSetCommand(ID));

        assertEquals(List.of(true), host.deletedBranch);
    }

    @Test
    void cancellingDoesNothingAfterAMergeOrAClosing() {
        for (var finished : List.of(ChangeSetStatus.MERGED, ChangeSetStatus.CLOSED)) {
            revising(imported(false), finished);

            new WithdrawChangeSetCommandHandler(
                            changeSets, _ -> Optional.of(new DeliveryTarget("acme/demo", "main")), host, new InMemoryReviews())
                    .handle(new WithdrawChangeSetCommand(ID));

            assertEquals(finished, changeSets.stored().status());
        }
        assertTrue(host.withdrawn.isEmpty());
    }

    // ---------------------------------------------------------------- authors

    @Test
    void theAuthorsAreSortedAndEmptyWithoutAChangeSet() {
        var handler = new FindAuthorsQueryHandler(changeSets);
        assertEquals(List.of(), handler.handle(new FindAuthorsQuery(ID)).getResponse());

        revising(
                new Follow("h", "b", false, Set.of("bob", "alice"), Set.of(), 0, null, null, null, null, null, null, List.of(), null, null),
                ChangeSetStatus.OPEN);

        assertEquals(List.of("alice", "bob"), handler.handle(new FindAuthorsQuery(ID)).getResponse());
        assertFalse(changeSets.published.size() > 0);
    }

    private static GateRecord approved(String digest) {
        return new GateRecord(
                new GateRecord.Assessment(new RiskTier(2), List.of()),
                List.of(new GateRecord.DecidedGate(
                        "test",
                        GateRecord.Subject.CHANGE,
                        new RiskTier(2), java.time.Instant.EPOCH,
                        List.of(new GateRecord.Decision("code-owner", "owner", true, null, digest, Instant.EPOCH)))));
    }
}
