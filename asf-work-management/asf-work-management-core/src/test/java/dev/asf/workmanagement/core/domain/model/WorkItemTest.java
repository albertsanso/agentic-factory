package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.ActionNotAllowedException;
import dev.asf.workmanagement.core.domain.event.DeliveryRequestedEvent;
import dev.asf.workmanagement.core.domain.event.IntentReceivedEvent;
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
    void aNewWorkItemTakesTheIntentAndAnnouncesItself() {
        var workItem = WorkItem.createNew(intent, WORKFLOW);

        assertEquals(WorkItemStatus.RECEIVED, workItem.status());
        assertEquals(intent.id(), workItem.intentId());
        assertEquals("demo", workItem.repository());
        assertEquals("Add an endpoint", workItem.description());
        assertEquals(WORKFLOW, workItem.workflow());
        assertEquals(1, workItem.getEvents().size());
        var event = assertInstanceOf(IntentReceivedEvent.class, workItem.getEvents().getFirst());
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

        workItem.retry();

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertNull(workItem.blockedReason());
        assertNotEquals(FIRST, workItem.runId());
        var event = assertInstanceOf(StageRequestedEvent.class, workItem.getEvents().getLast());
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

            assertEquals(status, assertThrows(ActionNotAllowedException.class, workItem::retry).status());
            assertThrows(ActionNotAllowedException.class, () -> workItem.answer("yes"));

            assertEquals(status, workItem.status());
            assertNull(workItem.runId());
            assertTrue(workItem.clarifications().isEmpty());
            assertFalse(workItem.hasEvents());
        }
    }

    @Test
    void anAnswerKeepsTheReasonAsItsQuestion() {
        var workItem = existing(WorkItemStatus.BLOCKED, "implement", "Which service?");

        workItem.answer("Payments");

        assertEquals(
                List.of(new Clarification("implement", "Which service?", "Payments")), workItem.clarifications());
        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertInstanceOf(StageRequestedEvent.class, workItem.getEvents().getLast());
    }

    @Test
    void anEmptyAnswerIsRejectedAndLeavesTheItemBlocked() {
        var workItem = existing(WorkItemStatus.BLOCKED, "implement", "Which service?");

        assertThrows(IllegalArgumentException.class, () -> workItem.answer(" "));
        assertThrows(IllegalArgumentException.class, () -> workItem.answer(null));

        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
        assertEquals("Which service?", workItem.blockedReason());
        assertTrue(workItem.clarifications().isEmpty());
        assertFalse(workItem.hasEvents());
    }

    @Test
    void noTransitionLeavesCancelled() {
        var workItem = waiting("test", FIRST);

        workItem.cancel();
        workItem.cancel();
        assertFalse(workItem.enterStage("test", FIRST, null));
        assertFalse(workItem.enterStage("test", SECOND, FIRST));
        workItem.complete(FIRST);
        workItem.block(FIRST, "late");
        assertThrows(ActionNotAllowedException.class, workItem::retry);
        assertThrows(ActionNotAllowedException.class, workItem::pause);
        assertThrows(ActionNotAllowedException.class, workItem::resume);

        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
        assertEquals(1, workItem.getEvents().size());
        assertInstanceOf(WorkItemCancelledEvent.class, workItem.getEvents().getFirst());
    }

    @Test
    void aDoneWorkItemCannotBeCancelled() {
        var workItem = existing(WorkItemStatus.DONE, "test", null);

        assertThrows(ActionNotAllowedException.class, workItem::cancel);

        assertEquals(WorkItemStatus.DONE, workItem.status());
        assertFalse(workItem.hasEvents());
    }

    @Test
    void aStageThatBecomesDueDuringAPauseIsRequestedOnceOnResuming() {
        var workItem = waiting("implement", FIRST);
        workItem.pause();

        assertFalse(workItem.enterStage("test", SECOND, FIRST));
        assertFalse(workItem.enterStage("test", SECOND, FIRST));
        assertEquals("test", workItem.dueStage());
        assertEquals("implement", workItem.stage());
        assertFalse(workItem.hasEvents());
        workItem.resume();

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("test", workItem.stage());
        assertNull(workItem.dueStage());
        var event = assertInstanceOf(StageRequestedEvent.class, workItem.getEvents().getFirst());
        assertEquals("test", event.stage());
        assertFalse(workItem.enterStage("test", SECOND, FIRST));
        assertTrue(workItem.enterStage("test", event.runId(), event.runId()));
        assertThrows(ActionNotAllowedException.class, workItem::resume);
        assertEquals(1, workItem.getEvents().size());
    }

    @Test
    void resumingWithoutADueStageRequestsNothing() {
        var running = waiting("implement", FIRST);
        running.pause();
        assertTrue(running.enterStage("implement", FIRST, null));
        running.resume();
        var received = existing(WorkItemStatus.RECEIVED, null, null);
        received.pause();
        received.resume();

        assertEquals(WorkItemStatus.IN_PROGRESS, running.status());
        assertEquals(WorkItemStatus.RECEIVED, received.status());
        assertFalse(running.hasEvents());
        assertFalse(received.hasEvents());
    }

    @Test
    void failureAndCompletionWorkDuringAPause() {
        var failed = waiting("implement", FIRST);
        failed.pause();
        failed.block(FIRST, "red build");
        var finished = waiting("test", FIRST);
        finished.pause();
        finished.complete(FIRST);

        assertEquals(WorkItemStatus.BLOCKED, failed.status());
        assertEquals(WorkItemStatus.DONE, finished.status());
    }

    @Test
    void aBlockedDoneOrCancelledWorkItemCannotBePaused() {
        for (var status : List.of(
                WorkItemStatus.BLOCKED, WorkItemStatus.PAUSED, WorkItemStatus.DONE, WorkItemStatus.CANCELLED)) {
            var workItem = existing(status, "test", null);

            assertThrows(ActionNotAllowedException.class, workItem::pause);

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
        workItem.pause();

        assertFalse(workItem.rework("implement", SECOND, FIRST));
        assertFalse(workItem.rework("implement", SECOND, FIRST));
        assertEquals("implement", workItem.dueStage());
        assertEquals("test", workItem.stage());
        assertEquals(1, workItem.reworkRounds());
        workItem.resume();

        assertEquals("implement", workItem.stage());
        assertEquals(1, workItem.reworkRounds());
        assertFalse(workItem.rework("implement", SECOND, FIRST));
        assertEquals(1, workItem.reworkRounds());
    }

    @Test
    void aCancelledWorkItemAcceptsNoRework() {
        var workItem = waiting("test", FIRST);
        workItem.cancel();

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

        retried.retry();
        answered.answer("Try the other way");

        assertEquals(0, retried.reworkRounds());
        assertEquals(0, answered.reworkRounds());
    }

    @Test
    void retryAnswerAndResumeKeepTheWorkflowVersion() {
        var workItem = waiting("test", FIRST);
        workItem.block(FIRST, "red build");
        workItem.retry();
        assertEquals(WORKFLOW, workItem.workflow());

        workItem.block(workItem.runId(), "which way?");
        workItem.answer("this way");
        assertEquals(WORKFLOW, workItem.workflow());

        workItem.pause();
        workItem.resume();
        assertEquals(WORKFLOW, workItem.workflow());
    }

    @Test
    void aGateIsAwaitedOnceHoweverOftenItIsAsked() {
        var workItem = awaiting();

        assertTrue(workItem.awaitApproval(FIRST));

        assertEquals(WorkItemStatus.AWAITING_APPROVAL, workItem.status());
        assertEquals("test", workItem.stage());
        assertEquals(FIRST, workItem.runId());
        assertFalse(workItem.hasEvents());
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
        cancelled.cancel();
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
                assertThrows(ActionNotAllowedException.class, workItem::retry).status());
        assertThrows(ActionNotAllowedException.class, () -> workItem.answer("yes"));
        assertThrows(ActionNotAllowedException.class, workItem::resume);
        workItem.cancel();

        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
        assertFalse(workItem.awaitingApproval());
    }

    @Test
    void resumingBeforeTheDecisionAwaitsApprovalAgainWithoutARun() {
        var workItem = awaiting();

        workItem.pause();
        assertEquals(WorkItemStatus.PAUSED, workItem.status());
        assertTrue(workItem.awaitApproval(FIRST));
        assertEquals(WorkItemStatus.PAUSED, workItem.status());
        workItem.resume();

        assertEquals(WorkItemStatus.AWAITING_APPROVAL, workItem.status());
        assertFalse(workItem.hasEvents());
    }

    @Test
    void aGateReachedDuringAPauseOpensAndTheWorkItemStaysPaused() {
        var workItem = waiting("test", FIRST);
        workItem.pause();

        assertTrue(workItem.awaitApproval(FIRST));

        assertEquals(WorkItemStatus.PAUSED, workItem.status());
        workItem.resume();
        assertEquals(WorkItemStatus.AWAITING_APPROVAL, workItem.status());
    }

    @Test
    void approvedDuringAPauseTheNextStageStartsOnResuming() {
        var workItem = awaiting();
        workItem.pause();

        assertFalse(workItem.enterStage("deploy", SECOND, FIRST));
        workItem.resume();

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("deploy", workItem.stage());
        assertInstanceOf(StageRequestedEvent.class, workItem.getEvents().getFirst());
    }

    @Test
    void theLastGateApprovedDuringAPauseCompletesTheWorkItem() {
        var workItem = awaiting();
        workItem.pause();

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
        workItem.pause();

        assertFalse(workItem.requestChanges("implement", SECOND, FIRST, "Name it /health"));
        assertFalse(workItem.requestChanges("implement", SECOND, FIRST, "Name it /health"));
        assertEquals("implement", workItem.dueStage());
        assertEquals(1, workItem.clarifications().size());
        workItem.resume();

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
        cancelled.cancel();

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
        var event = assertInstanceOf(DeliveryRequestedEvent.class, workItem.getEvents().getFirst());
        assertEquals(FIRST, event.runId());
        assertEquals(1, workItem.getEvents().size());
    }

    @Test
    void deliveryRequestedAgainOrForAnotherRunOrAfterACancelChangesNothing() {
        var again = waiting("test", FIRST);
        again.awaitDelivery(FIRST);
        assertFalse(again.awaitDelivery(FIRST));
        assertEquals(1, again.getEvents().size());

        var other = waiting("test", SECOND);
        assertFalse(other.awaitDelivery(FIRST));
        assertEquals(WorkItemStatus.IN_PROGRESS, other.status());
        assertFalse(other.hasEvents());

        var cancelled = waiting("test", FIRST);
        cancelled.cancel();
        var events = cancelled.getEvents().size();
        assertFalse(cancelled.awaitDelivery(FIRST));
        assertEquals(WorkItemStatus.CANCELLED, cancelled.status());
        assertEquals(events, cancelled.getEvents().size());
    }

    @Test
    void aWorkItemInDeliveryCanBeCancelledButNotPausedOrAnswered() {
        var workItem = waiting("test", FIRST);
        workItem.awaitDelivery(FIRST);

        assertEquals(WorkItemStatus.DELIVERING, assertThrows(ActionNotAllowedException.class, workItem::pause).status());
        assertThrows(ActionNotAllowedException.class, () -> workItem.answer("x"));
        assertThrows(ActionNotAllowedException.class, workItem::retry);

        workItem.cancel();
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
        var before = workItem.getEvents().size();

        workItem.retry();

        assertEquals(WorkItemStatus.DELIVERING, workItem.status());
        assertNull(workItem.blockedReason());
        assertEquals(FIRST, workItem.runId());
        assertEquals(before + 1, workItem.getEvents().size());
        var event = assertInstanceOf(DeliveryRequestedEvent.class, workItem.getEvents().getLast());
        assertEquals(FIRST, event.runId());
    }

    @Test
    void aFailedDeliveryCannotBeAnswered() {
        var workItem = waiting("test", FIRST);
        workItem.awaitDelivery(FIRST);
        workItem.block(FIRST, "App not installed");

        assertThrows(ActionNotAllowedException.class, () -> workItem.answer("try again"));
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
        cancelled.cancel();
        assertFalse(cancelled.revise("implement", SECOND_RUN, FIRST, Clarification.Kind.REVIEW, "x", false));
        assertEquals(WorkItemStatus.CANCELLED, cancelled.status());
    }

    @Test
    void feedbackDuringAPauseWaitsForTheResume() {
        var workItem = inReview();
        workItem.pause();
        assertEquals(WorkItemStatus.PAUSED, workItem.status());
        var before = workItem.getEvents().size();

        assertFalse(workItem.revise("implement", SECOND_RUN, FIRST, Clarification.Kind.REVIEW, "x", false));
        assertEquals(WorkItemStatus.PAUSED, workItem.status());
        // The round has started, but no stage is requested yet.
        assertEquals(before + 1, workItem.getEvents().size());
        assertInstanceOf(ReworkRoundStartedEvent.class, workItem.getEvents().getLast());

        workItem.resume();

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("implement", workItem.stage());
        assertInstanceOf(StageRequestedEvent.class, workItem.getEvents().getLast());
    }

    @Test
    void resumingWithoutFeedbackReturnsToReview() {
        var workItem = inReview();
        workItem.pause();

        workItem.resume();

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
        paused.pause();
        paused.merged();
        assertEquals(WorkItemStatus.DONE, paused.status());
    }

    @Test
    void aMergeDoesNotReviveACancelledWorkItem() {
        var workItem = inReview();
        workItem.cancel();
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
                workItem.getEvents().stream()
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
        cancelled.cancel();
        cancelled.closed("pull request closed");
        assertEquals(WorkItemStatus.CANCELLED, cancelled.status());
        assertNull(cancelled.blockedReason());
    }

    @Test
    void aPersonCanCancelInReview() {
        var workItem = inReview();
        workItem.cancel();
        assertEquals(WorkItemStatus.CANCELLED, workItem.status());
    }

    @Test
    void usedUpRoundsBlockAtTheFirstStageAndARetryRunsItWithTheChecks() {
        var workItem = inReview();

        workItem.blockInReview(FIRST, "implement", "Rounds used up", Clarification.Kind.CHECKS, "build failed");

        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
        assertEquals("implement", workItem.stage());
        assertEquals("Rounds used up", workItem.blockedReason());
        assertFalse(workItem.inReview());
        assertFalse(workItem.delivering());

        workItem.retry();

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        var event = assertInstanceOf(StageRequestedEvent.class, workItem.getEvents().getLast());
        assertEquals("implement", event.stage());
        assertEquals(
                Clarification.feedback("test", Clarification.Kind.CHECKS, "build failed"),
                workItem.clarifications().getLast());
    }

    @Test
    void blockingInReviewTwiceOrAfterReviewChangesNothing() {
        var workItem = inReview();
        workItem.blockInReview(FIRST, "implement", "Rounds used up", Clarification.Kind.CHECKS, "red");
        workItem.blockInReview(FIRST, "implement", "Rounds used up", Clarification.Kind.CHECKS, "red");
        assertEquals(1, workItem.clarifications().size());

        var other = waiting("test", FIRST);
        other.blockInReview(FIRST, "implement", "x", Clarification.Kind.CHECKS, "red");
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
        var done = WorkItem.createNew(intent, WORKFLOW);
        done.complete(FIRST);
        var cancelled = WorkItem.createNew(intent, WORKFLOW);
        cancelled.cancel();
        cancelled.cancel();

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
        assertEquals(BlockCause.STAGE, ((WorkItemBlockedEvent) only(failed, WorkItemBlockedEvent.class)).cause());

        var delivering = waiting("test", FIRST);
        assertTrue(delivering.awaitDelivery(FIRST));
        delivering.block(FIRST, "no key");
        assertEquals(
                BlockCause.DELIVERY, ((WorkItemBlockedEvent) only(delivering, WorkItemBlockedEvent.class)).cause());

        var checks = inReview();
        checks.blockInReview(FIRST, "implement", "Rounds used up", Clarification.Kind.CHECKS, "red");
        checks.blockInReview(FIRST, "implement", "Rounds used up", Clarification.Kind.CHECKS, "red");
        assertEquals(BlockCause.CHECKS, ((WorkItemBlockedEvent) only(checks, WorkItemBlockedEvent.class)).cause());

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
        return workItem.getEvents().stream().filter(type::isInstance).count();
    }

    private static Object only(WorkItem workItem, Class<?> type) {
        assertEquals(1, count(workItem, type), type.getSimpleName());
        return workItem.getEvents().stream().filter(type::isInstance).findFirst().orElseThrow();
    }

    private static WorkItem existing(WorkItemStatus status, String stage, String blockedReason) {
        return WorkItem.createExisting(
                new WorkItemId(UUID.randomUUID()),
                UUID.randomUUID(),
                "demo",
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
}
