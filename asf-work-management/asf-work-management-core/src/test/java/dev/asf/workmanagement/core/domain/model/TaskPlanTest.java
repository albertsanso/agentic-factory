package dev.asf.workmanagement.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.event.PlanCreatedEvent;
import dev.asf.workmanagement.core.domain.event.TasksBlockedEvent;
import dev.asf.workmanagement.core.domain.event.TasksFinishedEvent;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class TaskPlanTest {

    private static final WorkItemId ITEM = new WorkItemId(new UUID(0, 1));
    private static final RunId PASS = new RunId(new UUID(0, 2));
    private static final RunId NEXT = new RunId(new UUID(0, 3));
    private static final RunId PLANNER = new RunId(new UUID(0, 4));

    private TaskPlan plan;

    private static PlannedTask task(String id, String... dependsOn) {
        return new PlannedTask(id, "Title of " + id, List.of(dependsOn), List.of("AC-1"));
    }

    private void started(int maxParallel, PlannedTask... tasks) {
        plan = TaskPlan.createNew(ITEM, "implement", PLANNER, maxParallel, PASS, List.of(tasks));
        advance();
    }

    private void advance() {
        plan.advance(() -> true);
    }

    private List<TaskState> states() {
        return plan.tasks().stream().map(task -> plan.progress(task.id()).state()).toList();
    }

    private void expect(TaskState... states) {
        assertEquals(Arrays.asList(states), states());
    }

    private RunId run(String id) {
        return plan.progress(id).runs().getLast();
    }

    private void outcome(String id, TaskOutcome outcome) {
        plan.record(id, outcome);
        advance();
    }

    private void succeed(String id) {
        outcome(id, new TaskOutcome.Succeeded(run(id)));
    }

    private void merge(String id) {
        outcome(id, new TaskOutcome.Merged(plan.progress(id).merge()));
    }

    private void fail(String id, String reason) {
        outcome(id, new TaskOutcome.Failed(run(id), reason));
    }

    private void conflict(String id) {
        outcome(id, new TaskOutcome.Conflicted(plan.progress(id).merge(), List.of("a.txt")));
    }

    private <T> List<T> events(Class<T> type) {
        return plan.getEvents().stream().filter(type::isInstance).map(type::cast).toList();
    }

    @Test
    void startsTasksInTheOrderOfTheirDependenciesAndSaysOnceWhenAllAreDone() {
        started(3, task("T1"), task("T2"), task("T3", "T1", "T2"));
        assertEquals(3, events(PlanCreatedEvent.class).getFirst().tasks());
        expect(TaskState.RUNNING, TaskState.RUNNING, TaskState.WAITING);

        succeed("T1");
        merge("T1");
        expect(TaskState.DONE, TaskState.RUNNING, TaskState.WAITING);

        succeed("T2");
        // Succeeded is not enough: its changes must be there.
        expect(TaskState.DONE, TaskState.MERGING, TaskState.WAITING);
        merge("T2");
        expect(TaskState.DONE, TaskState.DONE, TaskState.RUNNING);
        assertEquals(List.of("T1", "T2"), plan.progress("T3").included());

        succeed("T3");
        merge("T3");
        advance();

        assertFalse(plan.hasOpenTasks());
        assertEquals(PASS, events(TasksFinishedEvent.class).getFirst().pass());
        assertEquals(1, events(TasksFinishedEvent.class).size());
        assertEquals(List.of(), events(TasksBlockedEvent.class));
    }

    @Test
    void keepsToTheLimitUntilATaskIsMergedOrBlocked() {
        started(3, task("T1"), task("T2"), task("T3"), task("T4"), task("T5"));
        expect(TaskState.RUNNING, TaskState.RUNNING, TaskState.RUNNING, TaskState.WAITING, TaskState.WAITING);

        succeed("T1");
        expect(TaskState.MERGING, TaskState.RUNNING, TaskState.RUNNING, TaskState.WAITING, TaskState.WAITING);
        merge("T1");
        expect(TaskState.DONE, TaskState.RUNNING, TaskState.RUNNING, TaskState.RUNNING, TaskState.WAITING);
        fail("T2", "why");
        expect(TaskState.DONE, TaskState.BLOCKED, TaskState.RUNNING, TaskState.RUNNING, TaskState.RUNNING);
    }

    @Test
    void mergesOneTaskAtATime() {
        started(3, task("T1"), task("T2"));
        succeed("T2");
        succeed("T1");

        assertNull(plan.progress("T1").merge());
        merge("T2");

        assertEquals(run("T1"), plan.progress("T1").result());
        assertTrue(plan.progress("T1").merge() != null);
    }

    @Test
    void goesOnAfterABlockAndNamesEveryBlockedTaskOnceAtTheEnd() {
        started(3, task("T1"), task("T2"), task("T3"), task("T4", "T1"));
        fail("T1", "unclear");
        fail("T2", "too hard");
        assertEquals(List.of(), events(TasksBlockedEvent.class));

        succeed("T3");
        assertEquals(List.of(), events(TasksBlockedEvent.class));
        merge("T3");
        advance();

        expect(TaskState.BLOCKED, TaskState.BLOCKED, TaskState.DONE, TaskState.WAITING);
        var blocked = events(TasksBlockedEvent.class);
        assertEquals(1, blocked.size());
        assertEquals(PASS, blocked.getFirst().pass());
        assertEquals(
                "2 of 4 tasks are blocked.\n\nTask T1 (Title of T1): unclear\n\nTask T2 (Title of T2): too hard",
                blocked.getFirst().reason());
    }

    @Test
    void aResumeRunsBlockedTasksOnlyAndThenThoseThatWaitForThem() {
        started(3, task("T1"), task("T2"), task("T3", "T1"));
        fail("T1", "unclear");
        succeed("T2");
        merge("T2");
        var before = run("T1");

        plan.enter(NEXT);
        advance();

        expect(TaskState.RUNNING, TaskState.DONE, TaskState.WAITING);
        assertNotEquals(before, run("T1"));
        assertEquals(1, plan.progress("T2").runs().size());
        assertEquals(List.of("T2"), plan.progress("T1").included());
        succeed("T1");
        merge("T1");
        succeed("T3");
        merge("T3");
        assertEquals(NEXT, events(TasksFinishedEvent.class).getFirst().pass());
    }

    @Test
    void aResumeAfterABlockedMergeMergesAgainWithoutTheTask() {
        started(3, task("T1"));
        succeed("T1");
        var first = plan.progress("T1").merge();
        outcome("T1", new TaskOutcome.MergeFailed(first, "no sandbox"));
        expect(TaskState.BLOCKED);
        assertTrue(events(TasksBlockedEvent.class).getFirst().reason().contains("no sandbox"));

        plan.enter(NEXT);
        advance();

        expect(TaskState.MERGING);
        assertNotEquals(first, plan.progress("T1").merge());
        assertEquals(1, plan.progress("T1").runs().size());
        // The first merge is no longer the one that counts.
        outcome("T1", new TaskOutcome.Merged(first));
        expect(TaskState.MERGING);
        merge("T1");
        expect(TaskState.DONE);
    }

    @Test
    void anAgentResolvesAConflictBeforeAnythingElseIsMerged() {
        started(3, task("T1"), task("T2"), task("T3"));
        succeed("T1");
        merge("T1");
        succeed("T2");
        var work = plan.progress("T2").result();
        var conflicted = plan.progress("T2").merge();
        conflict("T2");

        expect(TaskState.DONE, TaskState.RUNNING, TaskState.RUNNING);
        assertEquals(List.of("a.txt"), plan.progress("T2").files());
        assertEquals(conflicted, plan.progress("T2").merge());
        assertEquals(work, plan.progress("T2").result());
        succeed("T3");
        assertNull(plan.progress("T3").merge());

        succeed("T2");
        assertEquals(run("T2"), plan.progress("T2").result());
        assertTrue(plan.progress("T2").merge() != null);
        assertNull(plan.progress("T3").merge());
        merge("T2");
        assertTrue(plan.progress("T3").merge() != null);
        merge("T3");
        assertEquals(1, events(TasksFinishedEvent.class).size());
    }

    @Test
    void aConflictThatNobodyResolvedHoldsNobodyUpAndIsMergedAgainOnAResume() {
        started(3, task("T1"), task("T2"));
        succeed("T1");
        var work = run("T1");
        conflict("T1");
        succeed("T2");
        fail("T1", "markers");
        merge("T2");
        expect(TaskState.BLOCKED, TaskState.DONE);

        plan.enter(NEXT);
        advance();

        expect(TaskState.MERGING, TaskState.DONE);
        assertEquals(work, plan.progress("T1").result());
    }

    @Test
    void startsNothingWhileTheWorkIsPausedAndMergesOn() {
        started(1, task("T1"), task("T2"));
        var asked = new AtomicInteger();
        succeed("T1");
        plan.record("T1", new TaskOutcome.Merged(plan.progress("T1").merge()));

        plan.advance(() -> {
            asked.incrementAndGet();
            return false;
        });

        expect(TaskState.DONE, TaskState.WAITING);
        assertEquals(1, asked.get());
        assertFalse(plan.ended());

        plan.enter(NEXT);
        advance();
        expect(TaskState.DONE, TaskState.RUNNING);
    }

    @Test
    void aConflictWaitsForTheEndOfThePauseToo() {
        started(2, task("T1"), task("T2"));
        succeed("T1");
        plan.record("T1", new TaskOutcome.Conflicted(plan.progress("T1").merge(), List.of("a.txt")));
        plan.advance(() -> false);

        assertEquals(1, plan.progress("T1").runs().size());
        assertFalse(plan.ended());
        advance();
        assertEquals(2, plan.progress("T1").runs().size());
        assertTrue(plan.progress("T1").resolving());
    }

    @Test
    void theEndOfAPauseDoesNotRunABlockedTaskAgainWhileOthersRun() {
        started(2, task("T1"), task("T2"));
        fail("T1", "unclear");

        plan.enter(NEXT);
        advance();

        expect(TaskState.BLOCKED, TaskState.RUNNING);
        succeed("T2");
        merge("T2");
        assertEquals(NEXT, events(TasksBlockedEvent.class).getFirst().pass());
    }

    @Test
    void aRepeatedOrLateOutcomeChangesNothing() {
        started(2, task("T1"), task("T2"));
        var first = run("T1");
        fail("T1", "unclear");
        succeed("T2");
        var merge = plan.progress("T2").merge();
        merge("T2");
        plan.enter(NEXT);
        advance();
        var before = List.of(plan.progress("T1"), plan.progress("T2"));

        outcome("T1", new TaskOutcome.Succeeded(first));
        outcome("T1", new TaskOutcome.Failed(first, "again"));
        outcome("T2", new TaskOutcome.Merged(merge));
        outcome("T2", new TaskOutcome.MergeFailed(merge, "late"));
        outcome("T9", new TaskOutcome.Succeeded(first));
        plan.enter(NEXT);

        assertEquals(before, List.of(plan.progress("T1"), plan.progress("T2")));
    }
}
