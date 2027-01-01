package dev.asf.issuetracking.core;

import static dev.asf.issuetracking.core.World.ANN;
import static dev.asf.issuetracking.core.World.EVE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.api.DeliveryStatus;
import dev.asf.issuetracking.core.domain.model.RefusalReason;
import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import dev.asf.issuetracking.core.domain.model.TrackedStatus;
import dev.asf.issuetracking.core.domain.model.TrackerAccount;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.IntentIntake;
import dev.asf.workmanagement.api.WorkItemStatus;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AnswersAndReportsTest {

    private final World world = new World();

    private WorkItemId started() {
        world.tracker.label(1);
        world.look();
        world.report();
        return world.intake.id("label-1");
    }

    private WorkItemId asking(String question) {
        var id = started();
        world.set(id, WorkItemStatus.BLOCKED, question, "q1");
        world.report();
        return id;
    }

    @Test
    void aRefusalThatHappensWhileTheIssueIsReportedIsStillSaid() {
        world.tracker.label(1);
        // No room: the work stays waiting, and the issue has nothing to show yet.
        world.storage.create(TrackedIssue.waiting(
                "label-1", "demo", 1, ANN, world.now, "ann"));
        // The other sweep refuses it between the read of the report and its end.
        world.storage.meanwhile = () -> world.row(1).refuse(RefusalReason.EDITED);

        world.report();
        world.report();

        assertEquals(1, world.own(1).size());
        assertTrue(world.own(1).getFirst().contains("was changed after the label was set"), world.own(1).getFirst());
    }

    @Test
    void theRequesterAnswersWithTheirNextComments() {
        asking("Which one?");
        world.tracker.comment(1, ANN, "This one");
        world.tracker.comment(1, ANN, "and that one");

        world.takeAnswers();
        world.takeAnswers();
        world.report();

        assertEquals(List.of("ann:q1:This one\n\nand that one"), world.intake.answers);
        assertTrue(world.own(1).get(1).startsWith("This question was answered."), world.own(1).get(1));
    }

    @Test
    void othersAndCommentsOfTheFactoryDoNotAnswer() {
        asking("Which one?");
        world.tracker.comment(1, EVE, "I know");
        // The login of ann, taken by another account.
        world.tracker.comment(1, new TrackerAccount("ann-gh", 42), "Me too");

        world.takeAnswers();

        assertEquals(List.of(), world.intake.answers);
    }

    @Test
    void anAccountThatBelongsToAnotherUserNowDoesNotAnswer() {
        asking("Which one?");
        world.accounts.put("ann-gh", "bob");
        world.tracker.comment(1, ANN, "This one");

        world.takeAnswers();

        assertEquals(List.of(), world.intake.answers);
    }

    @Test
    void anEditedCommentIsNotTakenAndANewOneIsAskedFor() {
        asking("Which one?");
        world.tracker.editedComment(1, ANN, "Changed");

        world.takeAnswers();
        world.report();

        assertEquals(List.of(), world.intake.answers);
        assertTrue(world.own(1).get(1).contains("Write a new comment"));
        world.tracker.comment(1, ANN, "Again");
        world.takeAnswers();
        assertEquals(List.of("ann:q1:Again"), world.intake.answers);
    }

    @Test
    void aQuestionAnsweredElsewhereIsClosedAndTheCommentIsNotTaken() {
        var id = asking("Which one?");
        world.set(id, WorkItemStatus.IN_PROGRESS);
        world.tracker.comment(1, ANN, "Too late");

        world.takeAnswers();
        world.report();

        assertEquals(List.of(), world.intake.answers);
        assertTrue(world.own(1).get(1).startsWith("This question is closed."));
    }

    @Test
    void aCommentDoesNotAnswerAQuestionThatWasAskedAfterIt() {
        var id = asking("Which one?");
        world.tracker.comment(1, ANN, "For the first");
        world.set(id, WorkItemStatus.BLOCKED, "Another?", "q2");

        world.takeAnswers();
        world.report();
        world.takeAnswers();

        assertEquals(List.of(), world.intake.answers);
    }

    @Test
    void aRequesterWhoLostAccessLeavesTheWorkBlocked() {
        asking("Which one?");
        world.intake.answered = IntentIntake.Answered.NOT_ALLOWED;
        world.tracker.comment(1, ANN, "This one");

        world.takeAnswers();
        world.report();

        assertTrue(world.own(1).get(1).contains("Your next comment"));
    }

    @Test
    void aDeletedIssueDoesNotKeepTheOthersFromBeingAnswered() {
        asking("Which one?");
        world.tracker.label(2);
        world.look();
        var second = world.intake.id("label-2");
        world.set(second, WorkItemStatus.BLOCKED, "And here?", "q2");
        world.report();
        world.tracker.gone.add(1);
        world.tracker.comment(2, ANN, "Yes");

        world.takeAnswers();

        assertEquals(List.of("ann:q2:Yes"), world.intake.answers);
        assertTrue(world.row(1).silenced());
    }

    @Test
    void theProgressIsOneCommentThatChanges() {
        var id = started();
        world.set(id, WorkItemStatus.IN_PROGRESS);
        world.report();
        world.set(id, WorkItemStatus.PAUSED);
        world.report();
        var edits = world.tracker.edits;
        world.report();

        assertEquals(1, world.own(1).size());
        assertEquals(edits, world.tracker.edits);
        assertTrue(world.own(1).getFirst().contains("paused"));
    }

    @Test
    void theSpecificationIsAnnouncedPerGateAndNoCommentApprovesIt() {
        var id = started();
        var gate = UUID.randomUUID();
        world.set(id, WorkItemStatus.AWAITING_APPROVAL);
        world.openSpecificationGate(id, gate);
        world.report();

        assertTrue(world.own(1).get(1).startsWith("@ann-gh The specification"));
        assertTrue(world.own(1).get(1).contains("No comment here approves it"));
        world.gates.clear();
        world.set(id, WorkItemStatus.IN_PROGRESS);
        world.report();
        assertTrue(world.own(1).get(1).contains("does not wait for approval"));
    }

    @Test
    void thePullRequestIsAnnouncedOnceAndAMergeEndsWithoutAnotherComment() {
        var id = started();
        world.set(id, WorkItemStatus.IN_REVIEW);
        world.pullRequest(id, DeliveryStatus.OPEN);
        world.report();
        world.pullRequest(id, DeliveryStatus.REVISING);
        world.report();
        assertEquals(2, world.own(1).size());

        world.pullRequest(id, DeliveryStatus.MERGED);
        world.set(id, WorkItemStatus.DONE);
        world.report();

        assertEquals(2, world.own(1).size());
        assertTrue(world.own(1).getFirst().contains("the change was merged"));
        assertEquals(TrackedStatus.ENDED, world.status(1));
    }

    @Test
    void workThatEndsWithoutAMergeSaysSoAndTheIssueStaysOpen() {
        var id = started();
        world.set(id, WorkItemStatus.CANCELLED);

        world.report();
        world.report();

        assertEquals(2, world.own(1).size());
        assertTrue(world.own(1).get(1).contains("was cancelled"));
        assertEquals(TrackedStatus.ENDED, world.status(1));
    }

    @Test
    void aRefusalAndAWaitAreSaidOnce() {
        world.tracker.label(1, new TrackerAccount("stranger", 7), "t", "d");
        world.tracker.label(2);
        world.tracker.label(3);
        world.tracker.label(4);
        world.look();

        world.report();
        world.report();

        assertEquals(List.of("**Factory:** your account may not start work here, so nothing started."), world.own(1));
        assertTrue(world.own(4).getFirst().contains("waits until"));
    }

    @Test
    void aStopAfterPostingDoesNotPostTwice() {
        world.tracker.label(1);
        world.look();
        world.tracker.stopAfterPost = true;
        try {
            world.report();
        } catch (IllegalStateException stopped) {
            // The process is gone.
        }

        world.report();

        assertEquals(1, world.own(1).size());
        assertEquals(1, world.tracker.posts);
    }

    @Test
    void anOutageDelaysAndShowsThePresentStateAfterwards() {
        var id = started();
        world.tracker.failure = new TrackerUnavailable("down");
        world.set(id, WorkItemStatus.PAUSED);
        assertEquals(1, world.report());
        world.set(id, WorkItemStatus.BLOCKED, "Over before anybody saw it", "q0");
        // The new question is tried, fails too, and is over before GitHub answers again.
        assertEquals(1, world.report());
        world.set(id, WorkItemStatus.IN_REVIEW);
        world.tracker.failure = null;
        world.advance(Duration.ofMinutes(5));

        world.report();
        world.report();

        assertEquals(1, world.own(1).size());
        assertTrue(world.own(1).getFirst().contains("in review"));
    }

    @Test
    void anIssueThatRefusesCommentsIsLeftAloneAndItsWorkGoesOn() {
        var id = started();
        world.tracker.failure = new TrackerRefused("locked");
        world.set(id, WorkItemStatus.PAUSED);
        assertEquals(1, world.report());
        world.tracker.failure = null;
        world.set(id, WorkItemStatus.DONE);

        world.report();

        assertTrue(world.row(1).silenced());
        assertEquals(TrackedStatus.ENDED, world.status(1));
        assertFalse(world.own(1).getFirst().contains("done"));
    }
}
