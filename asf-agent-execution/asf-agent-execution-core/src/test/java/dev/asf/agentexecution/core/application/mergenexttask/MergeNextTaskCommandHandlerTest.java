package dev.asf.agentexecution.core.application.mergenexttask;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.FakeArtifacts;
import dev.asf.agentexecution.core.FakeMerges;
import dev.asf.agentexecution.core.FakeRuns;
import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.TaskChanges;
import dev.asf.agentexecution.core.application.requestmerge.RequestMergeCommand;
import dev.asf.agentexecution.core.application.requestmerge.RequestMergeCommandHandler;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.agentexecution.core.domain.model.TaskMergeStatus;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.EgressRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxMerge;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MergeNextTaskCommandHandlerTest {

    private static final WorkItemId ITEM = new WorkItemId(new UUID(0, 1));
    private static final RunId RUN = new RunId(new UUID(0, 2));
    private static final UUID MERGE = new UUID(0, 3);
    private static final Duration LEASE = Duration.ofMinutes(5);

    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };
    private final FakeArtifacts artifacts = new FakeArtifacts();
    private final FakeMerges merges = new FakeMerges();
    private final Sandboxes sandboxes = new Sandboxes();
    private final StageReports reports = new StageReports(artifacts);
    private final RunArtifacts runArtifacts = new RunArtifacts(artifacts);
    /** Of the run; each leaves an artifact of its own. */
    private int attempts;
    private final FakeRuns runs = new FakeRuns(null);
    private final MergeNextTaskCommandHandler handler = new MergeNextTaskCommandHandler(
            merges,
            new TaskChanges(runs, merges, reports, runArtifacts),
            reports,
            runArtifacts,
            sandboxes,
            new SandboxCleaner(sandboxes),
            clock,
            LEASE,
            Duration.ofSeconds(15),
            3);

    /** The run of the task started from {@code start} and left the patch {@code theirs}. */
    private void taskEnded(RunStart start, String theirs) {
        runs.run = Run.createExisting(
                RUN,
                new RunTask(ITEM, "implement", "coder", "demo", "Do it", "T2", start),
                new AgentVersionNumber(1, 0, 0), RunStatus.SUCCEEDED, ++attempts, null, "hash", true,
                new RunOutcome.Succeeded("s", "o"));
        runArtifacts.storeChanges(runs.run, attempts, new RunChanges("abc", Patch.of(theirs.getBytes())));
    }

    private RunStart combined(int id, String patch) {
        artifacts.store(new NewArtifact(
                new UUID(1, id), ITEM, "implement", "change-set", "2.0.0", null, 0,
                Map.of("baseCommit", "abc", "threeWay", "false"), patch.getBytes()));
        return reports.newest(ITEM).orElseThrow();
    }

    private void request() {
        new RequestMergeCommandHandler(merges, clock)
                .handle(new RequestMergeCommand(MERGE, ITEM, "implement", "T2", RUN, "demo"));
    }

    private boolean mergeNext() {
        return handler.handle(new MergeNextTaskCommand()).isSuccess();
    }

    private TaskMerge merge() {
        return merges.stored.get(MERGE);
    }

    private String change() {
        return new String(reports.changes(ITEM).orElseThrow().patch().bytes());
    }

    @Test
    void takesTheChangeOfTheTaskAsItIsWhenNothingWasMergedMeanwhile() {
        taskEnded(new RunStart("abc", null, null, null), "first");
        request();
        assertTrue(mergeNext());
        assertEquals("first", change());

        taskEnded(reports.newest(ITEM).orElseThrow(), "first and second");
        merges.stored.clear();
        new RequestMergeCommandHandler(merges, clock)
                .handle(new RequestMergeCommand(new UUID(0, 4), ITEM, "implement", "T2", RUN, "demo"));
        assertTrue(mergeNext());

        assertEquals("first and second", change());
        assertEquals(List.of(), sandboxes.specs);
        var stored = reports.newest(ITEM).orElseThrow();
        assertEquals("abc", stored.baseCommit());
    }

    @Test
    void mergesInASandboxWhenAnotherTaskWasMergedMeanwhile() {
        var start = combined(1, "common");
        combined(2, "common and other");
        taskEnded(start, "common and mine");
        sandboxes.result = "all";
        request();

        assertTrue(mergeNext());

        var spec = sandboxes.specs.getFirst();
        assertEquals(new SandboxId(new RunId(MERGE), 1), spec.id());
        assertEquals("demo", spec.repository());
        assertEquals(new ChangeSet("abc", Patch.of("common and other".getBytes())), spec.start());
        assertEquals(
                new SandboxMerge(Patch.of("common".getBytes()), Patch.of("common and mine".getBytes())), spec.merge());
        assertEquals("all", change());
        assertEquals(TaskMergeStatus.MERGED, merge().status());
        assertEquals(Set.of(), sandboxes.open);
        assertEquals(List.of("AttemptEndedEvent", "TaskMergedEvent"), merges.events);
    }

    @Test
    void aTaskWithoutChangesMergesCleanly() {
        combined(1, "other");
        taskEnded(new RunStart("abc", null, null, null), "");
        sandboxes.result = "other";
        request();

        assertTrue(mergeNext());

        assertEquals("other", change());
        assertEquals(Patch.of(new byte[0]), sandboxes.specs.getFirst().merge().ancestor());
    }

    @Test
    void aTaskThatNeverOpenedASandboxChangedNothing() {
        var start = combined(1, "other");
        taskEnded(start, "mine");
        artifacts.stored.values().removeIf(artifact -> artifact.type().equals("task-change-set"));
        request();

        assertTrue(mergeNext());

        assertEquals("other", change());
        assertEquals(TaskMergeStatus.MERGED, merge().status());
    }

    @Test
    void aConflictStoresNothingAndNamesItsFilesAndTheOtherSide() {
        var ours = combined(1, "other");
        taskEnded(new RunStart("abc", null, null, null), "mine");
        sandboxes.conflicts = List.of("a.txt");
        request();

        assertTrue(mergeNext());

        assertEquals("other", change());
        assertEquals(TaskMergeStatus.CONFLICT, merge().status());
        assertEquals(List.of("a.txt"), merge().files());
        assertEquals(ours, merge().ours());
        assertEquals(List.of("AttemptEndedEvent", "TaskMergeConflictEvent"), merges.events);
        assertEquals(Set.of(), sandboxes.open);
        assertFalse(mergeNext());
    }

    @Test
    void aRepeatedRequestMergesOnce() {
        taskEnded(new RunStart("abc", null, null, null), "first");
        request();
        assertTrue(mergeNext());
        request();

        assertFalse(mergeNext());

        assertEquals(1, artifacts.versions(ITEM, "implement", "change-set").size());
    }

    @Test
    void triesAgainWithoutASandboxAndFailsAfterTheLastAttempt() {
        combined(1, "other");
        taskEnded(new RunStart("abc", null, null, null), "mine");
        sandboxes.failure = new SandboxException(Reason.UNAVAILABLE, "not reachable");
        request();

        for (int attempt = 1; attempt <= 3; attempt++) {
            assertEquals(TaskMergeStatus.PENDING, merge().status());
            assertTrue(mergeNext());
            assertFalse(mergeNext());
            now = now.plusSeconds(15);
        }

        assertEquals(TaskMergeStatus.FAILED, merge().status());
        assertEquals("TaskMergeFailedEvent", merges.events.getLast());
        assertEquals("other", change());
    }

    @Test
    void aMergeThatIsRefusedFailsAtOnce() {
        combined(1, "other");
        taskEnded(new RunStart("abc", null, null, null), "mine");
        sandboxes.failure = new SandboxException(Reason.REJECTED, "does not fit");
        request();

        assertTrue(mergeNext());

        assertEquals(TaskMergeStatus.FAILED, merge().status());
    }

    @Test
    void anotherAttemptTakesOverWhenTheFirstStopsInBetween() {
        combined(1, "other");
        taskEnded(new RunStart("abc", null, null, null), "mine");
        sandboxes.result = "all";
        request();
        sandboxes.onCreate = () -> {
            // Its process stops here, and its time runs out while another one looks for work.
            sandboxes.onCreate = () -> {};
            now = now.plus(LEASE);
            assertTrue(mergeNext());
            assertEquals("all", change());
            sandboxes.result = "late";
        };

        assertTrue(mergeNext());

        assertEquals("all", change());
        assertEquals(2, merge().attempt());
        assertEquals(1, merges.events.stream().filter("TaskMergedEvent"::equals).count());
        // One end for each attempt, so the sandbox of each is removed, also if nobody comes back for it.
        assertEquals(2, merges.events.stream().filter("AttemptEndedEvent"::equals).count());
        assertEquals(Set.of(), sandboxes.open);
    }

    @Test
    void failsWhenNobodyCameBackFromTheLastAttempt() {
        merges.stored.put(MERGE, TaskMerge.createExisting(
                MERGE, ITEM, "implement", "T2", RUN, "demo", TaskMergeStatus.PENDING, 3, now, null, List.of()));

        assertTrue(mergeNext());

        assertEquals(TaskMergeStatus.FAILED, merge().status());
        assertEquals(List.of("AttemptEndedEvent", "TaskMergeFailedEvent"), merges.events);
    }

    @Test
    void aMergeThatWasWithdrawnMeanwhileStoresNothing() {
        combined(1, "other");
        taskEnded(new RunStart("abc", null, null, null), "mine");
        sandboxes.result = "all";
        sandboxes.onCreate = () -> merges.updatePending(ITEM, TaskMerge::withdraw);
        request();

        assertTrue(mergeNext());

        assertEquals("other", change());
        assertEquals(TaskMergeStatus.WITHDRAWN, merge().status());
        assertEquals(List.of("AttemptEndedEvent"), merges.events);
        assertEquals(Set.of(), sandboxes.open);
    }

    private static class Sandboxes implements SandboxApi {

        final List<SandboxSpec> specs = new ArrayList<>();
        final Set<SandboxId> open = new HashSet<>();
        String result = "";
        List<String> conflicts = List.of();
        SandboxException failure;
        Runnable onCreate = () -> {};

        @Override
        public void create(SandboxSpec spec) {
            if (failure != null) {
                throw failure;
            }
            specs.add(spec);
            open.add(spec.id());
            onCreate.run();
        }

        @Override
        public List<String> conflicts(SandboxId id) {
            return conflicts;
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            return Optional.of(new ChangeSet("abc", Patch.of(result.getBytes())));
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<EgressRequest> egress(SandboxId id) {
            return List.of();
        }

        @Override
        public void destroy(SandboxId id) {
            open.remove(id);
        }

        @Override
        public List<String> repositories() {
            throw new UnsupportedOperationException();
        }
    }
}
