package dev.asf.changedelivery.core.application;

import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.FactoryAddress;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.application.deliverchange.DeliverChangeCommand;
import dev.asf.changedelivery.core.application.deliverchange.DeliverChangeCommandHandler;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommand;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommandHandler;
import dev.asf.changedelivery.core.ReviewPosting;
import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestOpenedEvent;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.governance.api.GateRecord;
import dev.asf.governance.api.GateRecords;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeliverChangeTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 7));
    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final CodeChange CHANGE = new CodeChange("0123abc", Patch.of("diff --git a/A b/A\n+x\n".getBytes()));
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-02T03:04:05Z"), ZoneOffset.UTC);

    private final InMemoryChangeSets changeSets = new InMemoryChangeSets(ID);
    private final FakeHost host = new FakeHost();
    private final FakeWorkspace workspace = new FakeWorkspace();
    private WorkItemStatus status = WorkItemStatus.DELIVERING;
    private Optional<CodeChange> change = Optional.of(CHANGE);
    private Optional<GateRecord> gates = Optional.empty();
    private Optional<DeliveryTarget> target = Optional.of(new DeliveryTarget("acme/demo", "main"));

    private List<Specification> specifications = List.of();

    private DeliverChangeCommandHandler deliver;
    private WithdrawChangeSetCommandHandler withdraw;

    @BeforeEach
    void handlers() {
        WorkItemApi workItems = new WorkItems(() -> status);
        var results = results(
                () -> new StageResults.Results(
                        change, List.of(new StageOutput("implement", "coder", "Changed it", false)), Optional.empty()),
                () -> specifications);
        GateRecords records = _ -> gates;
        DeliveryTargets targets = _ -> target;
        deliver = new DeliverChangeCommandHandler(
                changeSets, targets, workItems, results, records, _ -> List.of(), host, workspace, CLOCK, new FactoryAddress(null, false), new ReviewPosting(new InMemoryReviews(), _ -> Optional.empty(), null, null, null, host), NoMerges.INSTANCE);
        withdraw = new WithdrawChangeSetCommandHandler(changeSets, targets, host, new InMemoryReviews());
    }

    private void request() {
        assertTrue(deliver.handle(new DeliverChangeCommand(ID, RUN)).isSuccess());
    }

    @Test
    void opensOnePullRequestWithTheApprovedChange() {
        request();

        var changeSet = changeSets.stored();
        assertEquals(ChangeSetStatus.OPEN, changeSet.status());
        assertEquals(1, changeSet.number());
        assertEquals("asf/" + ID, changeSet.branch());
        assertEquals("commit-1", changeSet.commit());
        assertEquals(CHANGE.digest(), changeSet.digest());
        assertEquals(List.of("open asf/" + ID + " main"), host.calls);
        assertEquals(CHANGE.patch(), workspace.patches.getFirst());
        assertEquals(CHANGE.baseCommit(), workspace.bases.getFirst());
        assertEquals(Instant.parse("2026-01-02T03:04:05Z"), workspace.dates.getFirst());
        var opened = assertInstanceOf(PullRequestOpenedEvent.class, changeSets.published.getFirst());
        assertEquals(RUN, opened.runId());
        assertEquals(1, opened.number());
    }

    @Test
    void aRepeatedRequestRecordsTheOutcomeAgainWithoutPushing() {
        request();
        request();

        assertEquals(1, workspace.patches.size());
        assertEquals(1, host.opened);
        assertEquals(2, changeSets.published.size());
        assertEquals(1, changeSets.count());
    }

    @Test
    void twoSimultaneousRequestsPushOnce() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var go = new CountDownLatch(1);
            var first = executor.submit(() -> {
                go.await();
                request();
                return null;
            });
            var second = executor.submit(() -> {
                go.await();
                request();
                return null;
            });
            go.countDown();
            first.get();
            second.get();
        }

        assertEquals(1, workspace.patches.size());
        assertEquals(1, host.opened);
    }

    @Test
    void anEmptyChangeOpensNothing() {
        change = Optional.empty();

        request();

        assertEquals(ChangeSetStatus.EMPTY, changeSets.stored().status());
        assertTrue(host.calls.isEmpty());
        assertTrue(workspace.patches.isEmpty());
        var opened = assertInstanceOf(PullRequestOpenedEvent.class, changeSets.published.getFirst());
        assertNull(opened.number());
        assertNull(opened.url());
    }

    @Test
    void aBlankPatchIsEmptyToo() {
        change = Optional.of(new CodeChange("0123abc", Patch.of("  \n".getBytes())));

        request();

        assertEquals(ChangeSetStatus.EMPTY, changeSets.stored().status());
    }

    @Test
    void anotherDigestThanTheApprovedOneIsRefused() {
        gates = Optional.of(approved("0".repeat(64)));

        request();

        assertEquals(ChangeSetStatus.FAILED, changeSets.stored().status());
        assertTrue(changeSets.stored().reason().contains("approved"));
        assertTrue(host.calls.isEmpty());
        assertInstanceOf(DeliveryFailedEvent.class, changeSets.published.getFirst());
    }

    @Test
    void theApprovedDigestPasses() {
        gates = Optional.of(approved(CHANGE.digest()));

        request();

        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
    }

    @Test
    void aChangeThatDiffersFromTheRequestedOneIsRefusedOnRetry() {
        host.refuseCredential = "The App is not installed";
        request();
        assertEquals(ChangeSetStatus.FAILED, changeSets.stored().status());
        host.refuseCredential = null;
        change = Optional.of(new CodeChange("0123abc", Patch.of("diff --git a/B b/B\n+y\n".getBytes())));

        request();

        assertEquals(ChangeSetStatus.FAILED, changeSets.stored().status());
        assertTrue(changeSets.stored().reason().contains("not the one that was requested"));
        assertTrue(workspace.patches.isEmpty());
    }

    @Test
    void aCancelledWorkItemGetsNothingPushed() {
        status = WorkItemStatus.CANCELLED;

        request();

        assertEquals(ChangeSetStatus.WITHDRAWN, changeSets.stored().status());
        assertTrue(host.calls.isEmpty());
        assertTrue(changeSets.published.isEmpty());
    }

    @Test
    void aCancelBetweenPushAndOpeningClosesThePullRequestAndDeletesTheBranch() {
        host.beforeOpening = () -> withdraw.handle(new WithdrawChangeSetCommand(ID));

        request();

        assertEquals(ChangeSetStatus.WITHDRAWN, changeSets.stored().status());
        assertEquals("asf/" + ID, host.withdrawn.getLast());
        assertTrue(changeSets.published.isEmpty());
    }

    @Test
    void cancellingAnOpenPullRequestClosesItAndDeletesItsBranch() {
        request();

        withdraw.handle(new WithdrawChangeSetCommand(ID));
        withdraw.handle(new WithdrawChangeSetCommand(ID));

        assertEquals(ChangeSetStatus.WITHDRAWN, changeSets.stored().status());
        assertEquals(List.of("asf/" + ID, "asf/" + ID), host.withdrawn);
    }

    @Test
    void cancellingWithoutAChangeSetDoesNothing() {
        assertTrue(withdraw.handle(new WithdrawChangeSetCommand(ID)).isSuccess());

        assertEquals(0, changeSets.count());
        assertTrue(host.withdrawn.isEmpty());
    }

    @Test
    void aRefusalBlocksAndAnyOtherExceptionIsThrown() {
        workspace.refuse = "The patch does not apply";
        request();
        assertEquals(ChangeSetStatus.FAILED, changeSets.stored().status());
        assertEquals("The patch does not apply", changeSets.stored().reason());
        var failed = assertInstanceOf(DeliveryFailedEvent.class, changeSets.published.getFirst());
        assertEquals("The patch does not apply", failed.reason());

        var other = new FakeWorkspace();
        other.transientFailure = true;
        var again = new DeliverChangeCommandHandler(
                new InMemoryChangeSets(ID), _ -> target, new WorkItems(() -> status), results(
                        () -> new StageResults.Results(change, List.of(), Optional.empty()), List::of), _ -> Optional.empty(), _ -> List.of(), host, other, CLOCK, new FactoryAddress(null, false), new ReviewPosting(new InMemoryReviews(), _ -> Optional.empty(), null, null, null, host), NoMerges.INSTANCE);
        assertThrows(IllegalStateException.class, () -> again.handle(new DeliverChangeCommand(ID, RUN)));
    }

    @Test
    void aRepositoryWithoutATargetFails() {
        target = Optional.empty();

        request();

        assertEquals(ChangeSetStatus.FAILED, changeSets.stored().status());
        assertTrue(changeSets.stored().reason().contains("not configured"));
    }

    @Test
    void aRetryAfterAFailureDeliversTheSameChange() {
        host.refuseCredential = "The App is not installed on acme/demo";
        request();
        assertEquals(ChangeSetStatus.FAILED, changeSets.stored().status());
        assertEquals(1, changeSets.published.size());
        host.refuseCredential = null;
        var retried = new RunId(new UUID(0, 1));

        assertTrue(deliver.handle(new DeliverChangeCommand(ID, retried)).isSuccess());

        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
        assertNull(changeSets.stored().reason());
        assertEquals(1, changeSets.count());
        assertEquals(2, changeSets.published.size());
        assertEquals(1, host.opened);
    }

    @Test
    void usesTheDefaultBranchWithoutABase() {
        target = Optional.of(new DeliveryTarget("acme/demo", null));

        request();

        assertEquals("open asf/" + ID + " trunk", host.calls.getLast());
    }

    static StageResults results(
            java.util.function.Supplier<StageResults.Results> results,
            java.util.function.Supplier<List<Specification>> specifications) {
        return new StageResults() {
            @Override
            public Results of(WorkItemId workItemId) {
                return results.get();
            }

            @Override
            public List<Specification> specifications(WorkItemId workItemId) {
                return specifications.get();
            }
        };
    }

    /** The requester approved what to build, and the tier of the change asked nobody about the code. */
    @Test
    void anApprovedSpecificationIsNoApprovalOfAnotherChange() {
        specifications = List.of(new Specification(
                1, "specify", "analyst", new RunId(new UUID(0, 7)), Instant.EPOCH, "of-the-specification", "Health",
                List.of(new Specification.Criterion("AC-1", "It answers")), List.of(), List.of(), "", null));
        gates = Optional.of(new GateRecord(
                new GateRecord.Assessment(new RiskTier(0), List.of()),
                List.of(new GateRecord.DecidedGate(
                        "specify",
                        GateRecord.Subject.SPECIFICATION,
                        new RiskTier(0), java.time.Instant.EPOCH,
                        List.of(new GateRecord.Decision(
                                "requester", "ann", true, null, "of-the-specification", Instant.EPOCH))))));

        request();

        assertEquals(ChangeSetStatus.OPEN, changeSets.stored().status());
        assertEquals(CHANGE.digest(), changeSets.stored().digest());
    }

    private static GateRecord approved(String digest) {
        return new GateRecord(
                new GateRecord.Assessment(new RiskTier(2), List.of()),
                List.of(new GateRecord.DecidedGate(
                        "test",
                        GateRecord.Subject.CHANGE,
                        new RiskTier(2), java.time.Instant.EPOCH,
                        List.of(new GateRecord.Decision(
                                "code-owner", "owner", true, null, digest, Instant.EPOCH)))));
    }

    static class WorkItems implements WorkItemApi {

        private final java.util.function.Supplier<WorkItemStatus> status;

        WorkItems(java.util.function.Supplier<WorkItemStatus> status) {
            this.status = status;
        }

        @Override
        public Optional<WorkItemView> find(WorkItemId id) {
            return Optional.of(new WorkItemView(
                    id, "demo", "default", "Add an endpoint", status.get(), "test", null, List.of(), 0,
                    new WorkflowRef("simple", "1.1.0"), "requester", true));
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
}
