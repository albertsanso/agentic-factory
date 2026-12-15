package dev.asf.changedelivery.core.application;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.application.deliverchange.DeliverChangeCommand;
import dev.asf.changedelivery.core.application.deliverchange.DeliverChangeCommandHandler;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommand;
import dev.asf.changedelivery.core.application.withdrawchangeset.WithdrawChangeSetCommandHandler;
import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestOpenedEvent;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.Workspace;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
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
    private static final CodeChange CHANGE = new CodeChange("0123abc", "diff --git a/A b/A\n+x\n");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-02T03:04:05Z"), ZoneOffset.UTC);

    private final InMemoryChangeSets changeSets = new InMemoryChangeSets();
    private final FakeHost host = new FakeHost();
    private final FakeWorkspace workspace = new FakeWorkspace();
    private WorkItemStatus status = WorkItemStatus.DELIVERING;
    private Optional<CodeChange> change = Optional.of(CHANGE);
    private Optional<GateRecord> gates = Optional.empty();
    private Optional<DeliveryTarget> target = Optional.of(new DeliveryTarget("acme/demo", "main"));

    private DeliverChangeCommandHandler deliver;
    private WithdrawChangeSetCommandHandler withdraw;

    @BeforeEach
    void handlers() {
        WorkItemApi workItems = new WorkItems();
        StageResults results = _ -> new StageResults.Results(
                change, List.of(new StageOutput("implement", "coder", "Changed it", false)), Optional.empty());
        GateRecords records = _ -> gates;
        DeliveryTargets targets = _ -> target;
        deliver = new DeliverChangeCommandHandler(
                changeSets, targets, workItems, results, records, host, workspace, CLOCK, null);
        withdraw = new WithdrawChangeSetCommandHandler(changeSets, targets, host);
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
        change = Optional.of(new CodeChange("0123abc", "  \n"));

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
        change = Optional.of(new CodeChange("0123abc", "diff --git a/B b/B\n+y\n"));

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
                new InMemoryChangeSets(), _ -> target, new WorkItems(), _ -> new StageResults.Results(
                        change, List.of(), Optional.empty()), _ -> Optional.empty(), host, other, CLOCK, null);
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

    private static GateRecord approved(String digest) {
        return new GateRecord(
                new GateRecord.Assessment(new RiskTier(2), List.of()),
                List.of(new GateRecord.DecidedGate(
                        "test",
                        new RiskTier(2),
                        List.of(new GateRecord.Decision(
                                "code-owner", "owner", true, null, digest, Instant.EPOCH)))));
    }

    private class WorkItems implements WorkItemApi {

        @Override
        public Optional<WorkItemView> find(WorkItemId id) {
            return Optional.of(new WorkItemView(
                    id, "demo", "Add an endpoint", status, "test", null, List.of(), 0,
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
        public void block(WorkItemId id, RunId runId, String reason) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class Token implements Credential {}

    private static final class FakeHost implements SourceHost {

        final List<String> calls = new ArrayList<>();
        final List<String> withdrawn = new ArrayList<>();
        int opened;
        String refuseCredential;
        Runnable beforeOpening = () -> {};

        @Override
        public Credential credential(String repository) {
            if (refuseCredential != null) {
                throw new DeliveryRefused(refuseCredential);
            }
            return new Token();
        }

        @Override
        public String defaultBranch(Credential credential, String repository) {
            return "trunk";
        }

        @Override
        public synchronized PullRequest openPullRequest(
                Credential credential, String repository, String branch, String base, String title, String body) {
            beforeOpening.run();
            calls.add("open " + branch + " " + base);
            opened++;
            return new PullRequest(opened, "https://example.test/pull/" + opened);
        }

        @Override
        public void withdraw(Credential credential, String repository, String branch) {
            withdrawn.add(branch);
        }
    }

    private static final class FakeWorkspace implements Workspace {

        final List<String> patches = new ArrayList<>();
        final List<String> bases = new ArrayList<>();
        final List<Instant> dates = new ArrayList<>();
        String refuse;
        boolean transientFailure;

        @Override
        public synchronized String push(
                Credential credential,
                String repository,
                String baseCommit,
                String patch,
                String branch,
                String message,
                Instant date) {
            if (refuse != null) {
                throw new DeliveryRefused(refuse);
            }
            if (transientFailure) {
                throw new IllegalStateException("The platform is unavailable");
            }
            patches.add(patch);
            bases.add(baseCommit);
            dates.add(date);
            return "commit-" + patches.size();
        }
    }

    /** The row, stored by work item; events of every write are kept as they would be published. */
    private static final class InMemoryChangeSets implements ChangeSetRepository {

        final ConcurrentHashMap<WorkItemId, ChangeSet> rows = new ConcurrentHashMap<>();
        final List<org.albertsanso.commons.event.Event> published = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final java.util.concurrent.locks.ReentrantLock exclusive = new java.util.concurrent.locks.ReentrantLock();

        @Override
        public <T> T exclusively(WorkItemId workItemId, Supplier<T> work) {
            exclusive.lock();
            try {
                return work.get();
            } finally {
                exclusive.unlock();
            }
        }

        @Override
        public Optional<ChangeSet> find(WorkItemId workItemId) {
            return Optional.ofNullable(rows.get(workItemId)).map(InMemoryChangeSets::copy);
        }

        @Override
        public ChangeSet insertIfAbsent(ChangeSet changeSet) {
            return copy(rows.computeIfAbsent(changeSet.workItemId(), _ -> copy(changeSet)));
        }

        @Override
        public synchronized boolean update(WorkItemId workItemId, Consumer<ChangeSet> change) {
            var row = rows.get(workItemId);
            if (row == null) {
                return false;
            }
            var loaded = copy(row);
            change.accept(loaded);
            published.addAll(loaded.getEvents());
            rows.put(workItemId, copy(loaded));
            return true;
        }

        ChangeSet stored() {
            return copy(rows.get(ID));
        }

        int count() {
            return rows.size();
        }

        /** As loaded from storage: without events. */
        static ChangeSet copy(ChangeSet c) {
            return ChangeSet.createExisting(
                    c.workItemId(), c.runId(), c.repository(), c.baseCommit(), c.digest(), c.branch(), c.commit(),
                    c.number(), c.url(), c.status(), c.reason(), c.createdAt());
        }
    }
}
