package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.ActionNotAllowedException;
import dev.asf.workmanagement.core.AnotherQuestionException;
import dev.asf.workmanagement.core.domain.event.DeliveryRequestedEvent;
import dev.asf.workmanagement.core.domain.event.IntentReceivedEvent;
import dev.asf.workmanagement.core.domain.event.ReviewRequestedEvent;
import dev.asf.workmanagement.core.domain.event.ReworkRoundStartedEvent;
import dev.asf.workmanagement.core.domain.event.StageRequestedEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemBlockedEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemCancelledEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemDoneEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkItemTest {

    private static final WorkflowRef WORKFLOW = new WorkflowRef("simple", "1.0.0");
    private static final RunId FIRST = new RunId(new UUID(0, 1));
    private static final RunId SECOND = new RunId(new UUID(0, 2));
    private static final RunId THIRD = new RunId(new UUID(0, 3));

    private final Intent intent = Intent.createNew("api", "requester", "demo", "Add an endpoint", Instant.EPOCH);

    @Test
    void aPauseRemembersTheStageOfATaskThatBecameReadyAndAResumeRequestsItOnce() {
        var pass = new RunId(UUID.randomUUID());
        var workItem = WorkItem.createNew(intent, "default", WORKFLOW);
        workItem.enterStage("implement", pass, null);
        assertTrue(workItem.mayStartTasks(pass));
        assertFalse(workItem.mayStartTasks(new RunId(UUID.randomUUID())));

        workItem.pause("ann");
        assertFalse(workItem.mayStartTasks(new RunId(UUID.randomUUID())));
        assertNull(workItem.dueStage());
        assertFalse(workItem.mayStartTasks(pass));
        assertFalse(workItem.mayStartTasks(pass));
        assertEquals("implement", workItem.dueStage());

        workItem.resume("ann");
        assertEquals(
                1, workItem.getEvents().stream().filter(StageRequestedEvent.class::isInstance).count());
        assertFalse(workItem.mayStartTasks(pass));
        assertTrue(workItem.enterStage("implement", workItem.runId(), workItem.runId()));
        assertTrue(workItem.mayStartTasks(workItem.runId()));

        workItem.cancel("ann");
        assertFalse(workItem.mayStartTasks(workItem.runId()));
    }

    @Test
    void theOpenQuestionChangesWithEveryAnswerAndNotWithARetry() {
        var workItem = WorkItem.createNew(intent, "default", WORKFLOW);
        assertNull(workItem.openQuestion());
        workItem.enterStage("specify", FIRST, null);
        workItem.block(FIRST, "Which one?");
        var question = workItem.openQuestion();

        workItem.retry("ann");
        assertNull(workItem.openQuestion());
        workItem.block(workItem.runId(), "Which one?");
        assertEquals(question, workItem.openQuestion());

        workItem.answer("This one", "ann", question);
        workItem.block(workItem.runId(), "Which one?");
        assertNotEquals(question, workItem.openQuestion());
        assertThrows(AnotherQuestionException.class, () -> workItem.answer("Too late", "ann", question));
        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
        assertEquals(1, workItem.clarifications().size());
    }

    @Test
    void aNewWorkItemTakesTheIntentAndAnnouncesItself() {
        var workItem = WorkItem.createNew(intent, "default", WORKFLOW);

        assertEquals(WorkItemStatus.RECEIVED, workItem.status());
        assertEquals(intent.id(), workItem.intentId());
        assertEquals("demo", workItem.repository());
        assertEquals("Add an endpoint", workItem.description());
        assertEquals(WORKFLOW, workItem.workflow());
        assertEquals(1, withoutActions(workItem).size());
        var event = assertInstanceOf(IntentReceivedEvent.class, withoutActions(workItem).getFirst());
        assertEquals(workItem.id(), event.workItemId());
    }

    @Test
    void aLoadedWorkItemRecordsNoEvents() {
        assertFalse(existing(WorkItemStatus.RECEIVED, null, null).hasEvents());
    }

    @Test
    void enteringAStageEndsABlock() {
        var workItem = existing(WorkItemStatus.BLOCKED, "implement", "Which service?");

        assertTrue(workItem.enterStage("implement", FIRST, null));

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("implement", workItem.stage());
        assertNull(workItem.blockedReason());
        assertEquals(FIRST, workItem.runId());
    }

    @Test
    void blockingKeepsTheStage() {
        var workItem = waiting("test", FIRST);

        workItem.block(FIRST, "red build");

        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
        assertEquals("test", workItem.stage());
        assertEquals("red build", workItem.blockedReason());
    }

    @Test
    void theOutcomeOfAnotherRunChangesNothing() {
        var workItem = waiting("test", SECOND);

        workItem.block(FIRST, "late");
        workItem.complete(FIRST);
        assertFalse(workItem.enterStage("test", THIRD, FIRST));
        assertFalse(workItem.enterStage("implement", FIRST, null));

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("test", workItem.stage());
        assertEquals(SECOND, workItem.runId());
    }

    @Test
    void aRepeatedTransitionGivesTheSameAnswer() {
        var workItem = waiting("implement", FIRST);

        assertTrue(workItem.enterStage("test", SECOND, FIRST));
        assertTrue(workItem.enterStage("test", SECOND, FIRST));
        workItem.block(SECOND, "red build");
        assertTrue(workItem.enterStage("test", SECOND, FIRST));

        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
    }

    @Test
    void aWorkItemWithoutARunIdAcceptsAnyRun() {
        var blocked = existing(WorkItemStatus.IN_PROGRESS, "test", null);
        blocked.block(SECOND, "red build");
        var done = existing(WorkItemStatus.IN_PROGRESS, "test", null);
        done.complete(THIRD);
        var next = existing(WorkItemStatus.IN_PROGRESS, "implement", null);

        assertEquals(WorkItemStatus.BLOCKED, blocked.status());
        assertEquals(WorkItemStatus.DONE, done.status());
        assertTrue(next.enterStage("test", SECOND, FIRST));
    }

    @Test
    void aDoneWorkItemCanOnlyBeCompletedAgain() {
        var workItem = waiting("test", FIRST);
        workItem.complete(FIRST);

        workItem.complete(FIRST);

        assertEquals(WorkItemStatus.DONE, workItem.status());
        assertEquals("test", workItem.stage());
        var legacy = existing(WorkItemStatus.DONE, "test", null);
        assertThrows(IllegalStateException.class, () -> legacy.enterStage("test", SECOND, FIRST));
        assertThrows(IllegalStateException.class, () -> legacy.block(FIRST, "too late"));
    }

    @Test
    void aRetryRequestsTheStageWithANewRun() {
        var workItem = waiting("test", FIRST);
        workItem.block(FIRST, "red build");

        workItem.retry("ann");

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertNull(workItem.blockedReason());
        assertNotEquals(FIRST, workItem.runId());
        var event = assertInstanceOf(StageRequestedEvent.class, withoutActions(workItem).getLast());
        assertEquals("test", event.stage());
        assertEquals(workItem.runId(), event.runId());

        workItem.block(FIRST, "red build, delivered again");
        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
    }

    @Test
    void onlyABlockedWorkItemCanBeRetriedOrAnswered() {
        for (var status : WorkItemStatus.values()) {
            if (status == WorkItemStatus.BLOCKED) {
                continue;
            }
            var workItem = existing(status, "test", null);

            assertEquals(status, assertThrows(ActionNotAllowedException.class, () -> workItem.retry("ann")).status());
            assertThrows(ActionNotAllowedException.class, () -> workItem.answer("yes", "ann"));

            assertEquals(status, workItem.status());
            assertNull(workItem.runId());
            assertTrue(workItem.clarifications().isEmpty());
            assertTrue(withoutActions(workItem).isEmpty());
        }
    }

    @Test
    void anAnswerKeepsTheReasonAsItsQuestion() {
        var workItem = existing(WorkItemStatus.BLOCKED, "implement", "Which service?");

        workItem.answer("Payments", "ann");

        assertEquals(
                List.of(new Clarification("implement", "Which service?", "Payments")), workItem.clarifications());
        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertInstanceOf(StageRequestedEvent.class, withoutActions(workItem).getLast());
    }

    @Test
    void anEmptyAnswerIsRejectedAndLeavesTheItemBlocked() {
        var workItem = existing(WorkItemStatus.BLOCKED, "implement", "Which service?");

        assertThrows(IllegalArgumentException.class, () -> workItem.answer(" ", "ann"));
        assertThrows(IllegalArgumentException.class, () -> workItem.answer(null, "ann"));

        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
        assertEquals("Which service?", workItem.blockedReason());
        assertTrue(workItem.clarifications().isEmpty());
        assertTrue(withoutActions(workItem).isEmpty());
    }

    @Test
    void noTransitionLeavesCancelled() {
        var workItem = waiting("test", FIRST);

        workItem.cancel("ann");
        workItem.cancel("ann");
        assertFalse(workItem.enterStage("test", FIRST, null));
        assertFalse(workItem.enterStage("test", SECOND, FIRST));
        workItem.complete(FIRST);
        workItem.block(FIRST, "late");
        assertThrows(ActionNotAllowedException.class, () -> workItem.retry("ann"));
        assertThrows(ActionNotAllowedException.class, () -> workItem.pause("ann"));
        assertThrows(ActionNotAllowedException.class, () -> workItem.resume("ann"));

        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
        assertEquals(1, withoutActions(workItem).size());
        assertInstanceOf(WorkItemCancelledEvent.class, withoutActions(workItem).getFirst());
    }

    @Test
    void aDoneWorkItemCannotBeCancelled() {
        var workItem = existing(WorkItemStatus.DONE, "test", null);

        assertThrows(ActionNotAllowedException.class, () -> workItem.cancel("ann"));

        assertEquals(WorkItemStatus.DONE, workItem.status());
        assertTrue(withoutActions(workItem).isEmpty());
    }

    @Test
    void aStageThatBecomesDueDuringAPauseIsRequestedOnceOnResuming() {
        var workItem = waiting("implement", FIRST);
        workItem.pause("ann");

        assertFalse(workItem.enterStage("test", SECOND, FIRST));
        assertFalse(workItem.enterStage("test", SECOND, FIRST));
        assertEquals("test", workItem.dueStage());
        assertEquals("implement", workItem.stage());
        assertTrue(withoutActions(workItem).isEmpty());
        workItem.resume("ann");

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("test", workItem.stage());
        assertNull(workItem.dueStage());
        var event = assertInstanceOf(StageRequestedEvent.class, withoutActions(workItem).getFirst());
        assertEquals("test", event.stage());
        assertFalse(workItem.enterStage("test", SECOND, FIRST));
        assertTrue(workItem.enterStage("test", event.runId(), event.runId()));
        assertThrows(ActionNotAllowedException.class, () -> workItem.resume("ann"));
        assertEquals(1, withoutActions(workItem).size());
    }

    @Test
    void resumingWithoutADueStageRequestsNothing() {
        var running = waiting("implement", FIRST);
        running.pause("ann");
        assertTrue(running.enterStage("implement", FIRST, null));
        running.resume("ann");
        var received = existing(WorkItemStatus.RECEIVED, null, null);
        received.pause("ann");
        received.resume("ann");

        assertEquals(WorkItemStatus.IN_PROGRESS, running.status());
        assertEquals(WorkItemStatus.RECEIVED, received.status());
        assertTrue(withoutActions(running).isEmpty());
        assertTrue(withoutActions(received).isEmpty());
    }

    @Test
    void failureAndCompletionWorkDuringAPause() {
        var failed = waiting("implement", FIRST);
        failed.pause("ann");
        failed.block(FIRST, "red build");
        var finished = waiting("test", FIRST);
        finished.pause("ann");
        finished.complete(FIRST);

        assertEquals(WorkItemStatus.BLOCKED, failed.status());
        assertEquals(WorkItemStatus.DONE, finished.status());
    }

    @Test
    void aBlockedDoneOrCancelledWorkItemCannotBePaused() {
        for (var status : List.of(
                WorkItemStatus.BLOCKED, WorkItemStatus.PAUSED, WorkItemStatus.DONE, WorkItemStatus.CANCELLED)) {
            var workItem = existing(status, "test", null);

            assertThrows(ActionNotAllowedException.class, () -> workItem.pause("ann"));

            assertEquals(status, workItem.status());
        }
    }

    @Test
    void aRepeatedReworkCountsOnceAndGivesTheSameAnswer() {
        var workItem = waiting("test", FIRST);

        assertTrue(workItem.rework("implement", SECOND, FIRST));
        assertTrue(workItem.rework("implement", SECOND, FIRST));

        assertEquals(1, workItem.reworkRounds());
        assertEquals("implement", workItem.stage());
        assertEquals(SECOND, workItem.runId());
    }

    @Test
    void aLateReworkIsIgnored() {
        var workItem = waiting("test", SECOND);

        assertFalse(workItem.rework("implement", THIRD, FIRST));

        assertEquals(0, workItem.reworkRounds());
        assertEquals("test", workItem.stage());
        assertEquals(SECOND, workItem.runId());
    }

    @Test
    void reworkDuringAPauseKeepsTheStageAndCountsTheRoundOnce() {
        var workItem = waiting("test", FIRST);
        workItem.pause("ann");

        assertFalse(workItem.rework("implement", SECOND, FIRST));
        assertFalse(workItem.rework("implement", SECOND, FIRST));
        assertEquals("implement", workItem.dueStage());
        assertEquals("test", workItem.stage());
        assertEquals(1, workItem.reworkRounds());
        workItem.resume("ann");

        assertEquals("implement", workItem.stage());
        assertEquals(1, workItem.reworkRounds());
        assertFalse(workItem.rework("implement", SECOND, FIRST));
        assertEquals(1, workItem.reworkRounds());
    }

    @Test
    void aCancelledWorkItemAcceptsNoRework() {
        var workItem = waiting("test", FIRST);
        workItem.cancel("ann");

        assertFalse(workItem.rework("implement", SECOND, FIRST));

        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
        assertEquals(0, workItem.reworkRounds());
    }

    @Test
    void aRetryAndAnAnswerAllowTheFullNumberOfRoundsAgain() {
        var retried = waiting("test", FIRST);
        retried.rework("implement", SECOND, FIRST);
        retried.block(SECOND, "stuck");
        var answered = waiting("test", FIRST);
        answered.rework("implement", SECOND, FIRST);
        answered.block(SECOND, "stuck");

        retried.retry("ann");
        answered.answer("Try the other way", "ann");

        assertEquals(0, retried.reworkRounds());
        assertEquals(0, answered.reworkRounds());
    }

    @Test
    void retryAnswerAndResumeKeepTheWorkflowVersion() {
        var workItem = waiting("test", FIRST);
        workItem.block(FIRST, "red build");
        workItem.retry("ann");
        assertEquals(WORKFLOW, workItem.workflow());

        workItem.block(workItem.runId(), "which way?");
        workItem.answer("this way", "ann");
        assertEquals(WORKFLOW, workItem.workflow());

        workItem.pause("ann");
        workItem.resume("ann");
        assertEquals(WORKFLOW, workItem.workflow());
    }

    @Test
    void aGateIsAwaitedOnceHoweverOftenItIsAsked() {
        var workItem = awaiting();

        assertTrue(workItem.awaitApproval(FIRST));

        assertEquals(WorkItemStatus.AWAITING_APPROVAL, workItem.status());
        assertEquals("test", workItem.stage());
        assertEquals(FIRST, workItem.runId());
        assertTrue(withoutActions(workItem).isEmpty());
    }

    @Test
    void noGateOpensForAnotherRunABlockedOrAnEndedWorkItem() {
        var other = waiting("test", SECOND);
        assertFalse(other.awaitApproval(FIRST));
        var blocked = waiting("test", FIRST);
        blocked.block(FIRST, "red build");
        assertFalse(blocked.awaitApproval(FIRST));
        var done = waiting("test", FIRST);
        done.complete(FIRST);
        assertFalse(done.awaitApproval(FIRST));
        var cancelled = waiting("test", FIRST);
        cancelled.cancel("ann");
        assertFalse(cancelled.awaitApproval(FIRST));

        assertEquals(WorkItemStatus.IN_PROGRESS, other.status());
        assertEquals(WorkItemStatus.BLOCKED, blocked.status());
        assertEquals(WorkItemStatus.DONE, done.status());
        assertEquals(WorkItemStatus.CANCELLED, cancelled.status());
    }

    @Test
    void anApprovalMovesOnOrCompletes() {
        var next = awaiting();
        var last = awaiting();

        assertTrue(next.enterStage("deploy", SECOND, FIRST));
        last.complete(FIRST);

        assertEquals(WorkItemStatus.IN_PROGRESS, next.status());
        assertFalse(next.awaitingApproval());
        assertEquals(WorkItemStatus.DONE, last.status());
        assertFalse(last.awaitingApproval());
    }

    @Test
    void workThatAwaitsApprovalCanBeCancelledButNotAnsweredOrRetried() {
        var workItem = awaiting();

        assertEquals(
                WorkItemStatus.AWAITING_APPROVAL,
                assertThrows(ActionNotAllowedException.class, () -> workItem.retry("ann")).status());
        assertThrows(ActionNotAllowedException.class, () -> workItem.answer("yes", "ann"));
        assertThrows(ActionNotAllowedException.class, () -> workItem.resume("ann"));
        workItem.cancel("ann");

        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
        assertFalse(workItem.awaitingApproval());
    }

    @Test
    void resumingBeforeTheDecisionAwaitsApprovalAgainWithoutARun() {
        var workItem = awaiting();

        workItem.pause("ann");
        assertEquals(WorkItemStatus.PAUSED, workItem.status());
        assertTrue(workItem.awaitApproval(FIRST));
        assertEquals(WorkItemStatus.PAUSED, workItem.status());
        workItem.resume("ann");

        assertEquals(WorkItemStatus.AWAITING_APPROVAL, workItem.status());
        assertTrue(withoutActions(workItem).isEmpty());
    }

    @Test
    void aGateReachedDuringAPauseOpensAndTheWorkItemStaysPaused() {
        var workItem = waiting("test", FIRST);
        workItem.pause("ann");

        assertTrue(workItem.awaitApproval(FIRST));

        assertEquals(WorkItemStatus.PAUSED, workItem.status());
        workItem.resume("ann");
        assertEquals(WorkItemStatus.AWAITING_APPROVAL, workItem.status());
    }

    @Test
    void approvedDuringAPauseTheNextStageStartsOnResuming() {
        var workItem = awaiting();
        workItem.pause("ann");

        assertFalse(workItem.enterStage("deploy", SECOND, FIRST));
        workItem.resume("ann");

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("deploy", workItem.stage());
        assertInstanceOf(StageRequestedEvent.class, withoutActions(workItem).getFirst());
    }

    @Test
    void theLastGateApprovedDuringAPauseCompletesTheWorkItem() {
        var workItem = awaiting();
        workItem.pause("ann");

        workItem.complete(FIRST);

        assertEquals(WorkItemStatus.DONE, workItem.status());
        assertFalse(workItem.awaitingApproval());
    }

    @Test
    void requestedChangesReturnWithTheCommentAndAllRoundsOnce() {
        var workItem = waiting("test", FIRST);
        workItem.rework("implement", SECOND, FIRST);
        workItem.enterStage("test", THIRD, SECOND);
        workItem.awaitApproval(THIRD);
        var next = new RunId(new UUID(0, 4));

        assertTrue(workItem.requestChanges("implement", next, THIRD, "Name it /health"));
        assertTrue(workItem.requestChanges("implement", next, THIRD, "Name it /health"));

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("implement", workItem.stage());
        assertEquals(0, workItem.reworkRounds());
        assertEquals(List.of(Clarification.requestedChange("test", "Name it /health")), workItem.clarifications());
    }

    @Test
    void changesRequestedDuringAPauseReturnOnResuming() {
        var workItem = awaiting();
        workItem.pause("ann");

        assertFalse(workItem.requestChanges("implement", SECOND, FIRST, "Name it /health"));
        assertFalse(workItem.requestChanges("implement", SECOND, FIRST, "Name it /health"));
        assertEquals("implement", workItem.dueStage());
        assertEquals(1, workItem.clarifications().size());
        workItem.resume("ann");

        assertEquals("implement", workItem.stage());
        assertEquals(1, workItem.clarifications().size());
    }

    @Test
    void aLateRequestForChangesAlsoAfterDoneOrBlockedChangesNothing() {
        var moved = waiting("test", SECOND);
        var done = awaiting();
        done.complete(FIRST);
        var blocked = waiting("test", SECOND);
        blocked.block(SECOND, "red build");
        var cancelled = awaiting();
        cancelled.cancel("ann");

        for (var workItem : List.of(moved, done, blocked, cancelled)) {
            var status = workItem.status();
            assertFalse(workItem.requestChanges("implement", THIRD, FIRST, "late"));
            assertEquals(status, workItem.status());
            assertTrue(workItem.clarifications().isEmpty());
        }
    }

    @Test
    void anIntentNeedsEveryField() {
        assertThrows(
                IllegalArgumentException.class, () -> Intent.createNew("api", "requester", " ", "text", Instant.EPOCH));
        assertThrows(
                IllegalArgumentException.class, () -> Intent.createNew("api", "requester", "demo", null, Instant.EPOCH));
    }

    @Test
    void deliveryIsRequestedOnceForTheRunTheWorkItemWaitsFor() {
        var workItem = waiting("test", FIRST);

        assertTrue(workItem.awaitDelivery(FIRST));

        assertEquals(WorkItemStatus.DELIVERING, workItem.status());
        assertTrue(workItem.delivering());
        assertEquals(FIRST, workItem.runId());
        var event = assertInstanceOf(DeliveryRequestedEvent.class, withoutActions(workItem).getFirst());
        assertEquals(FIRST, event.runId());
        assertEquals(1, withoutActions(workItem).size());
    }

    @Test
    void deliveryRequestedAgainOrForAnotherRunOrAfterACancelChangesNothing() {
        var again = waiting("test", FIRST);
        again.awaitDelivery(FIRST);
        assertFalse(again.awaitDelivery(FIRST));
        assertEquals(1, withoutActions(again).size());

        var other = waiting("test", SECOND);
        assertFalse(other.awaitDelivery(FIRST));
        assertEquals(WorkItemStatus.IN_PROGRESS, other.status());
        assertTrue(withoutActions(other).isEmpty());

        var cancelled = waiting("test", FIRST);
        cancelled.cancel("ann");
        var events = withoutActions(cancelled).size();
        assertFalse(cancelled.awaitDelivery(FIRST));
        assertEquals(WorkItemStatus.CANCELLED, cancelled.status());
        assertEquals(events, withoutActions(cancelled).size());
    }

    @Test
    void aWorkItemInDeliveryCanBeCancelledButNotPausedOrAnswered() {
        var workItem = waiting("test", FIRST);
        workItem.awaitDelivery(FIRST);

        assertEquals(WorkItemStatus.DELIVERING, assertThrows(ActionNotAllowedException.class, () -> workItem.pause("ann")).status());
        assertThrows(ActionNotAllowedException.class, () -> workItem.answer("x", "ann"));
        assertThrows(ActionNotAllowedException.class, () -> workItem.retry("ann"));

        workItem.cancel("ann");
        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
        assertFalse(workItem.delivering());
    }

    @Test
    void theOutcomeOfDeliveryRespectsTheRun() {
        var workItem = waiting("test", FIRST);
        workItem.awaitDelivery(FIRST);

        workItem.complete(SECOND);
        workItem.block(SECOND, "late");
        assertEquals(WorkItemStatus.DELIVERING, workItem.status());

        workItem.complete(FIRST);
        assertEquals(WorkItemStatus.DONE, workItem.status());
        assertFalse(workItem.delivering());
    }

    @Test
    void aFailedDeliveryIsRetriedWithTheSameRunAndNoAgent() {
        var workItem = waiting("test", FIRST);
        workItem.awaitDelivery(FIRST);
        workItem.block(FIRST, "App not installed");
        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
        assertTrue(workItem.delivering());
        var before = withoutActions(workItem).size();

        workItem.retry("ann");

        assertEquals(WorkItemStatus.DELIVERING, workItem.status());
        assertNull(workItem.blockedReason());
        assertEquals(FIRST, workItem.runId());
        assertEquals(before + 1, withoutActions(workItem).size());
        var event = assertInstanceOf(DeliveryRequestedEvent.class, withoutActions(workItem).getLast());
        assertEquals(FIRST, event.runId());
    }

    @Test
    void aFailedDeliveryCannotBeAnswered() {
        var workItem = waiting("test", FIRST);
        workItem.awaitDelivery(FIRST);
        workItem.block(FIRST, "App not installed");

        assertThrows(ActionNotAllowedException.class, () -> workItem.answer("try again", "ann"));
        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
        assertTrue(workItem.clarifications().isEmpty());
    }

    private static final RunId SECOND_RUN = new RunId(UUID.randomUUID());
    private static final RunId THIRD_RUN = new RunId(UUID.randomUUID());

    private static WorkItem inReview() {
        var workItem = waiting("test", FIRST);
        workItem.awaitDelivery(FIRST);
        assertTrue(workItem.inReview(FIRST));
        return workItem;
    }

    @Test
    void anOpenPullRequestPutsTheWorkItemInReview() {
        var workItem = inReview();

        assertEquals(WorkItemStatus.IN_REVIEW, workItem.status());
        assertTrue(workItem.inReview());
        assertFalse(workItem.delivering());
        assertEquals(FIRST, workItem.runId());
    }

    @Test
    void reviewIsEnteredOnlyForTheDeliveredRun() {
        var workItem = waiting("test", FIRST);
        workItem.awaitDelivery(FIRST);

        assertFalse(workItem.inReview(SECOND_RUN));
        assertEquals(WorkItemStatus.DELIVERING, workItem.status());
        assertFalse(waiting("test", FIRST).inReview(FIRST));
    }

    @Test
    void checksReturnToTheFirstStageAndCountOneRound() {
        var workItem = inReview();

        assertTrue(workItem.revise("implement", SECOND_RUN, FIRST, Clarification.Kind.CHECKS, "build failed", true));

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("implement", workItem.stage());
        assertEquals(SECOND_RUN, workItem.runId());
        assertEquals(1, workItem.reworkRounds());
        assertFalse(workItem.inReview());
        assertEquals(
                List.of(Clarification.feedback("test", Clarification.Kind.CHECKS, "build failed")),
                workItem.clarifications());
    }

    @Test
    void aReviewAllowsAllRoundsAgain() {
        var workItem = inReview();
        workItem.revise("implement", SECOND_RUN, FIRST, Clarification.Kind.CHECKS, "red", true);
        workItem.awaitDelivery(SECOND_RUN);
        workItem.inReview(SECOND_RUN);
        assertEquals(1, workItem.reworkRounds());

        workItem.revise("implement", THIRD_RUN, SECOND_RUN, Clarification.Kind.REVIEW, "rename it", false);

        assertEquals(0, workItem.reworkRounds());
    }

    @Test
    void aConflictCountsNoRound() {
        var workItem = inReview();

        workItem.revise("implement", SECOND_RUN, FIRST, Clarification.Kind.CONFLICT, "A.java", false);

        assertEquals(0, workItem.reworkRounds());
    }

    @Test
    void feedbackIsAppliedOnce() {
        var workItem = inReview();
        workItem.revise("implement", SECOND_RUN, FIRST, Clarification.Kind.CHECKS, "red", true);

        assertTrue(workItem.revise("implement", SECOND_RUN, FIRST, Clarification.Kind.CHECKS, "red", true));

        assertEquals(1, workItem.reworkRounds());
        assertEquals(1, workItem.clarifications().size());
    }

    @Test
    void feedbackForAnotherRunChangesNothing() {
        var workItem = inReview();

        assertFalse(workItem.revise("implement", SECOND_RUN, THIRD_RUN, Clarification.Kind.REVIEW, "x", false));

        assertEquals(WorkItemStatus.IN_REVIEW, workItem.status());
        assertEquals(FIRST, workItem.runId());
        assertTrue(workItem.clarifications().isEmpty());
    }

    @Test
    void feedbackAfterAMergeOrACancelChangesNothing() {
        var merged = inReview();
        merged.merged();
        assertFalse(merged.revise("implement", SECOND_RUN, FIRST, Clarification.Kind.REVIEW, "x", false));
        assertEquals(WorkItemStatus.DONE, merged.status());

        var cancelled = inReview();
        cancelled.cancel("ann");
        assertFalse(cancelled.revise("implement", SECOND_RUN, FIRST, Clarification.Kind.REVIEW, "x", false));
        assertEquals(WorkItemStatus.CANCELLED, cancelled.status());
    }

    @Test
    void feedbackDuringAPauseWaitsForTheResume() {
        var workItem = inReview();
        workItem.pause("ann");
        assertEquals(WorkItemStatus.PAUSED, workItem.status());
        var before = withoutActions(workItem).size();

        assertFalse(workItem.revise("implement", SECOND_RUN, FIRST, Clarification.Kind.REVIEW, "x", false));
        assertEquals(WorkItemStatus.PAUSED, workItem.status());
        // The round has started, but no stage is requested yet.
        assertEquals(before + 1, withoutActions(workItem).size());
        assertInstanceOf(ReworkRoundStartedEvent.class, withoutActions(workItem).getLast());

        workItem.resume("ann");

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("implement", workItem.stage());
        assertInstanceOf(StageRequestedEvent.class, withoutActions(workItem).getLast());
    }

    @Test
    void resumingWithoutFeedbackReturnsToReview() {
        var workItem = inReview();
        workItem.pause("ann");

        workItem.resume("ann");

        assertEquals(WorkItemStatus.IN_REVIEW, workItem.status());
        assertTrue(workItem.inReview());
    }

    @Test
    void aMergeFinishesTheWorkItemWhateverItDoes() {
        for (var workItem : List.of(inReview(), waiting("test", FIRST), awaiting())) {
            workItem.merged();
            assertEquals(WorkItemStatus.DONE, workItem.status());
        }
        var blocked = waiting("test", FIRST);
        blocked.block(FIRST, "x");
        blocked.merged();
        assertEquals(WorkItemStatus.DONE, blocked.status());
        var paused = inReview();
        paused.pause("ann");
        paused.merged();
        assertEquals(WorkItemStatus.DONE, paused.status());
    }

    @Test
    void aMergeDoesNotReviveACancelledWorkItem() {
        var workItem = inReview();
        workItem.cancel("ann");
        workItem.merged();
        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
    }

    @Test
    void aClosingCancelsWithTheReasonOnce() {
        var workItem = inReview();

        workItem.closed("pull request closed");
        workItem.closed("pull request closed");

        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
        assertEquals("pull request closed", workItem.blockedReason());
        assertEquals(
                1,
                withoutActions(workItem).stream()
                        .filter(WorkItemCancelledEvent.class::isInstance)
                        .count());
    }

    @Test
    void aClosingChangesNothingForWorkThatIsDoneOrCancelled() {
        var done = waiting("test", FIRST);
        done.complete(FIRST);
        done.closed("pull request closed");
        assertEquals(WorkItemStatus.DONE, done.status());
        assertNull(done.blockedReason());

        var cancelled = inReview();
        cancelled.cancel("ann");
        cancelled.closed("pull request closed");
        assertEquals(WorkItemStatus.CANCELLED, cancelled.status());
        assertNull(cancelled.blockedReason());
    }

    @Test
    void aPersonCanCancelInReview() {
        var workItem = inReview();
        workItem.cancel("ann");
        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
    }

    @Test
    void usedUpRoundsBlockAtTheFirstStageAndARetryRunsItWithTheChecks() {
        var workItem = inReview();

        workItem.blockInReview(FIRST, "implement", "Rounds used up", Clarification.Kind.CHECKS, "build failed", List.of("coder"));

        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
        assertEquals("implement", workItem.stage());
        assertEquals("Rounds used up", workItem.blockedReason());
        assertFalse(workItem.inReview());
        assertFalse(workItem.delivering());

        workItem.retry("ann");

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        var event = assertInstanceOf(StageRequestedEvent.class, withoutActions(workItem).getLast());
        assertEquals("implement", event.stage());
        assertEquals(
                Clarification.feedback("test", Clarification.Kind.CHECKS, "build failed"),
                workItem.clarifications().getLast());
    }

    @Test
    void blockingInReviewTwiceOrAfterReviewChangesNothing() {
        var workItem = inReview();
        workItem.blockInReview(FIRST, "implement", "Rounds used up", Clarification.Kind.CHECKS, "red", List.of("coder"));
        workItem.blockInReview(FIRST, "implement", "Rounds used up", Clarification.Kind.CHECKS, "red", List.of("coder"));
        assertEquals(1, workItem.clarifications().size());

        var other = waiting("test", FIRST);
        other.blockInReview(FIRST, "implement", "x", Clarification.Kind.CHECKS, "red", List.of("coder"));
        assertEquals(WorkItemStatus.IN_PROGRESS, other.status());
    }

    @Test
    void aWorkItemIsDoneOnceWhicheverWayItEnds() {
        var completed = waiting("test", FIRST);
        completed.complete(FIRST);
        completed.complete(FIRST);
        completed.merged();
        var done = assertInstanceOf(WorkItemDoneEvent.class, only(completed, WorkItemDoneEvent.class));
        assertEquals("demo", done.repository());
        assertEquals(WORKFLOW, done.workflow());

        var merged = inReview();
        merged.merged();
        merged.merged();
        only(merged, WorkItemDoneEvent.class);

        var other = waiting("test", SECOND);
        other.complete(FIRST);
        assertEquals(0, count(other, WorkItemDoneEvent.class));
    }

    @Test
    void theDoneAndCancelledEventsSayWhenTheIntentArrived() {
        var done = WorkItem.createNew(intent, "default", WORKFLOW);
        done.complete(FIRST);
        var cancelled = WorkItem.createNew(intent, "default", WORKFLOW);
        cancelled.cancel("ann");
        cancelled.cancel("ann");

        assertEquals(
                Instant.EPOCH,
                ((WorkItemDoneEvent) only(done, WorkItemDoneEvent.class)).receivedAt());
        var event = (WorkItemCancelledEvent) only(cancelled, WorkItemCancelledEvent.class);
        assertEquals(Instant.EPOCH, event.receivedAt());
        assertEquals("demo", event.repository());
        assertEquals(WORKFLOW, event.workflow());
    }

    @Test
    void aBlockIsRecordedOnceWithWhereItHappened() {
        var failed = waiting("test", FIRST);
        failed.block(FIRST, "red build");
        failed.block(FIRST, "red build");
        var stuck = (WorkItemBlockedEvent) only(failed, WorkItemBlockedEvent.class);
        assertEquals(BlockCause.STAGE, stuck.cause());
        assertEquals(List.of(), stuck.roundsUsedBy());

        var rounds = waiting("test", FIRST);
        rounds.block(FIRST, "still defects", List.of("coder", "tester"));
        rounds.block(FIRST, "still defects", List.of("coder", "tester"));
        assertEquals(
                List.of("coder", "tester"),
                ((WorkItemBlockedEvent) only(rounds, WorkItemBlockedEvent.class)).roundsUsedBy());

        var delivering = waiting("test", FIRST);
        assertTrue(delivering.awaitDelivery(FIRST));
        delivering.block(FIRST, "no key");
        assertEquals(
                BlockCause.DELIVERY, ((WorkItemBlockedEvent) only(delivering, WorkItemBlockedEvent.class)).cause());

        var checks = inReview();
        checks.blockInReview(FIRST, "implement", "Rounds used up", Clarification.Kind.CHECKS, "red", List.of("coder"));
        checks.blockInReview(FIRST, "implement", "Rounds used up", Clarification.Kind.CHECKS, "red", List.of("coder"));
        var red = (WorkItemBlockedEvent) only(checks, WorkItemBlockedEvent.class);
        assertEquals(BlockCause.CHECKS, red.cause());
        assertEquals(List.of("coder"), red.roundsUsedBy());

        var other = waiting("test", SECOND);
        other.block(FIRST, "late");
        assertEquals(0, count(other, WorkItemBlockedEvent.class));
    }

    @Test
    void aRoundIsRecordedOnceWithItsCause() {
        var defects = waiting("test", FIRST);
        defects.rework("implement", SECOND, FIRST);
        defects.rework("implement", SECOND, FIRST);
        defects.rework("implement", THIRD, FIRST);
        assertEquals(ReworkCause.DEFECTS, cause(defects));

        var requested = awaiting();
        requested.requestChanges("implement", SECOND, FIRST, "Name it /health");
        requested.requestChanges("implement", SECOND, FIRST, "Name it /health");
        assertEquals(ReworkCause.REQUESTED_CHANGES, cause(requested));

        for (var kind : List.of(
                Clarification.Kind.REVIEW, Clarification.Kind.CHECKS, Clarification.Kind.CONFLICT)) {
            var revised = inReview();
            var counts = kind == Clarification.Kind.CHECKS;
            revised.revise("implement", SECOND, FIRST, kind, "text", counts);
            revised.revise("implement", SECOND, FIRST, kind, "text", counts);
            revised.revise("implement", THIRD, FIRST, kind, "text", counts);
            assertEquals(ReworkCause.valueOf(kind.name()), cause(revised));
        }
    }

    private static ReworkCause cause(WorkItem workItem) {
        return ((ReworkRoundStartedEvent) only(workItem, ReworkRoundStartedEvent.class)).cause();
    }

    private static long count(WorkItem workItem, Class<?> type) {
        return withoutActions(workItem).stream().filter(type::isInstance).count();
    }

    private static Object only(WorkItem workItem, Class<?> type) {
        assertEquals(1, count(workItem, type), type.getSimpleName());
        return withoutActions(workItem).stream().filter(type::isInstance).findFirst().orElseThrow();
    }

    private static WorkItem existing(WorkItemStatus status, String stage, String blockedReason) {
        return WorkItem.createExisting(
                new WorkItemId(UUID.randomUUID()),
                UUID.randomUUID(),
                "demo",
                "default",
                "text",
                status,
                stage,
                blockedReason,
                null,
                null,
                0,
                List.of(),
                WORKFLOW,
                false,
                false,
                false);
    }

    private static WorkItem waiting(String stage, RunId run) {
        return WorkItem.createExisting(
                new WorkItemId(UUID.randomUUID()),
                UUID.randomUUID(),
                "demo",
                "default",
                "text",
                WorkItemStatus.IN_PROGRESS,
                stage,
                null,
                run,
                null,
                0,
                List.of(),
                WORKFLOW,
                false,
                false,
                false);
    }

    private static WorkItem awaiting() {
        var workItem = waiting("test", FIRST);
        assertTrue(workItem.awaitApproval(FIRST));
        return workItem;
    }

    @Test
    void eachActionOfAPersonRecordsWhoActedAfterItIsAllowed() {
        var blocked = blocked();
        blocked.retry("ann");
        assertEquals(java.util.List.of("RETRY:ann"), actions(blocked));

        var paused = waiting("test", FIRST);
        paused.pause("bob");
        paused.resume("cy");
        assertEquals(java.util.List.of("PAUSE:bob", "RESUME:cy"), actions(paused));

        var cancelled = waiting("test", FIRST);
        cancelled.cancel("dan");
        assertEquals(java.util.List.of("CANCEL:dan"), actions(cancelled));

        var answered = blocked();
        answered.answer("Payments", "eve");
        assertEquals(java.util.List.of("ANSWER:eve"), actions(answered));
    }

    @Test
    void aRefusedActionAndARepeatedCancelRecordNobody() {
        var running = waiting("test", FIRST);
        assertThrows(ActionNotAllowedException.class, () -> running.resume("ann"));
        assertThrows(ActionNotAllowedException.class, () -> running.retry("ann"));
        assertTrue(actions(running).isEmpty());

        var cancelled = waiting("test", FIRST);
        cancelled.cancel("ann");
        cancelled.cancel("bob");
        assertEquals(java.util.List.of("CANCEL:ann"), actions(cancelled));
    }

    @Test
    void closingThePullRequestRecordsNoPerson() {
        var workItem = waiting("test", FIRST);
        workItem.closed("The pull request was closed");

        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
        assertTrue(actions(workItem).isEmpty());
    }

    private static WorkItem blocked() {
        var workItem = waiting("test", FIRST);
        workItem.block(FIRST, "red build");
        return workItem;
    }

    private static java.util.List<String> actions(WorkItem workItem) {
        return workItem.getEvents().stream()
                .filter(dev.asf.workmanagement.core.domain.event.WorkItemActionTakenEvent.class::isInstance)
                .map(dev.asf.workmanagement.core.domain.event.WorkItemActionTakenEvent.class::cast)
                .map(event -> event.action() + ":" + event.actor())
                .toList();
    }

    /** The events of the work item, without the record of who acted, which the older tests do not look at. */
    private static java.util.List<org.albertsanso.commons.event.DomainEvent> withoutActions(WorkItem workItem) {
        return workItem.getEvents().stream()
                .filter(event -> !(event instanceof dev.asf.workmanagement.core.domain.event.WorkItemActionTakenEvent))
                .map(event -> (org.albertsanso.commons.event.DomainEvent) event)
                .toList();
    }

    private static final WorkflowRef REVIEW = new WorkflowRef("review", "1.0.0");

    private WorkItem review() {
        return WorkItem.createReview(intent, "default", REVIEW, 7, "https://example.test/pull/7");
    }

    @Test
    void aNewReviewRequestsItsImportAndNoStage() {
        var workItem = review();

        assertEquals(WorkItemStatus.RECEIVED, workItem.status());
        assertEquals(7, workItem.reviewNumber());
        var event = assertInstanceOf(ReviewRequestedEvent.class, withoutActions(workItem).getFirst());
        assertEquals("requester", event.requester());
        assertEquals("demo", event.repository());
        assertEquals(7, event.pullRequest());
    }

    @Test
    void aReviewBlockedBeforeItsFirstStageImportsAgainOnARetryAndTakesNoAnswer() {
        var workItem = review();
        workItem.block(null, "The pull request is too large");
        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
        assertThrows(ActionNotAllowedException.class, () -> workItem.answer("try harder", "someone"));

        workItem.retry("someone");

        assertEquals(WorkItemStatus.RECEIVED, workItem.status());
        assertNull(workItem.stage());
        assertNull(workItem.blockedReason());
        var events = withoutActions(workItem);
        assertInstanceOf(ReviewRequestedEvent.class, events.getLast());
        assertTrue(events.stream().noneMatch(StageRequestedEvent.class::isInstance));
    }

    @Test
    void aReviewCanBeCancelledOrPausedBeforeItsFirstStage() {
        var cancelled = review();
        cancelled.cancel("someone");
        assertEquals(WorkItemStatus.CANCELLED, cancelled.status());
        assertFalse(cancelled.enterStage("review", FIRST, null));

        var paused = review();
        paused.pause("someone");
        assertFalse(paused.enterStage("review", FIRST, null));
        paused.resume("someone");
        assertEquals(WorkItemStatus.IN_PROGRESS, paused.status());
        assertEquals("review", paused.stage());

        var resumedEarly = review();
        resumedEarly.pause("someone");
        resumedEarly.resume("someone");
        assertEquals(WorkItemStatus.RECEIVED, resumedEarly.status());
    }

    /** In every state, an action is listed exactly when its method lets a person act. */
    @Test
    void theAllowedActionsAreThoseWhoseMethodsSucceed() {
        var states = new java.util.LinkedHashMap<String, java.util.function.Supplier<WorkItem>>();
        for (var status : WorkItemStatus.values()) {
            states.put(
                    status.name(),
                    () -> existing(status, "test", status == WorkItemStatus.BLOCKED ? "Which service?" : null));
        }
        states.put("received, before the first stage", () -> existing(WorkItemStatus.RECEIVED, null, null));
        states.put("blocked in delivery", () -> flagged(WorkItemStatus.BLOCKED, true, false));
        states.put("paused in review", () -> flagged(WorkItemStatus.PAUSED, false, true));
        states.put("blocked in review", () -> {
            var workItem = flagged(WorkItemStatus.IN_REVIEW, false, true);
            workItem.blockInReview(FIRST, "implement", "used up", Clarification.Kind.CHECKS, "red", List.of("coder"));
            assertEquals(WorkItemStatus.BLOCKED, workItem.status());
            return workItem;
        });
        states.put("blocked before the first stage", () -> {
            var workItem = review();
            workItem.block(null, "The pull request is too large");
            return workItem;
        });
        var attempts = java.util.Map.<WorkItemAction, java.util.function.Consumer<WorkItem>>of(
                WorkItemAction.ANSWER, workItem -> workItem.answer("yes", "ann"),
                WorkItemAction.RETRY, workItem -> workItem.retry("ann"),
                WorkItemAction.CANCEL, workItem -> workItem.cancel("ann"),
                WorkItemAction.PAUSE, workItem -> workItem.pause("ann"),
                WorkItemAction.RESUME, workItem -> workItem.resume("ann"));

        states.forEach((name, state) -> attempts.forEach((action, attempt) -> {
            var workItem = state.get();
            var listed = workItem.allowedActions().contains(action);
            try {
                attempt.accept(workItem);
            } catch (ActionNotAllowedException refused) {
                assertTrue(actions(workItem).isEmpty(), name);
            }
            // A repeated cancel is not refused, but nobody acted either.
            assertEquals(listed, !actions(workItem).isEmpty(), action + " when " + name);
        }));
    }

    private static WorkItem flagged(WorkItemStatus status, boolean delivering, boolean inReview) {
        return WorkItem.createExisting(
                new WorkItemId(UUID.randomUUID()),
                UUID.randomUUID(),
                "demo",
                "default",
                "Add an endpoint",
                status,
                "test",
                null,
                FIRST,
                null,
                0,
                List.of(),
                WORKFLOW,
                false,
                delivering,
                inReview);
    }

    @Test
    void workOfACampaignNamesItAndIsReceivedAsAnyOther() {
        var link = new dev.asf.workmanagement.core.domain.model.CampaignLink(UUID.randomUUID(), true);
        var workItem = WorkItem.createForCampaign(
                new dev.asf.platform.kernel.WorkItemId(UUID.randomUUID()), intent, "default", WORKFLOW, link);

        assertEquals(link, workItem.campaign());
        assertEquals(1, workItem.getEvents().size());
        assertNull(WorkItem.createNew(intent, "default", WORKFLOW).campaign());
    }

}
