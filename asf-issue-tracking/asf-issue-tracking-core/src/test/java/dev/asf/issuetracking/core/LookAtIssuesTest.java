package dev.asf.issuetracking.core;

import static dev.asf.issuetracking.core.World.ANN;
import static dev.asf.issuetracking.core.World.EVE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.issuetracking.core.domain.model.RefusalReason;
import dev.asf.issuetracking.core.domain.model.TrackedStatus;
import dev.asf.issuetracking.core.domain.model.TrackerAccount;
import dev.asf.workmanagement.api.IntentIntake;
import dev.asf.workmanagement.api.WorkItemStatus;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class LookAtIssuesTest {

    private final World world = new World();

    private void seenAgain() {
        world.advance(Duration.ofMinutes(2));
        world.look();
    }

    @Test
    void aLabelOfAUserStartsOneWorkItemUnderTheirName() {
        world.tracker.label(1);

        var round = world.look();
        seenAgain();

        assertEquals(1, round.started());
        assertEquals(1, world.intake.submitted.size());
        var intent = world.intake.submitted.values().iterator().next();
        assertEquals("ann", intent.user());
        assertEquals("ann-gh", intent.account());
        assertEquals(TrackedStatus.STARTED, world.status(1));
    }

    @Test
    void theAuthorOfTheIssueDoesNotMatter() {
        // The tracker says who set the label, and nothing about the author.
        world.tracker.label(1, ANN, "From an outsider", "text");
        world.look();

        assertEquals("ann", world.intake.submitted.values().iterator().next().user());
    }

    @Test
    void aLabelRemovedBeforeItWasSeenStartsNothing() {
        world.tracker.label(1);
        world.tracker.unlabel(1);

        world.look();

        assertTrue(world.intake.submitted.isEmpty());
    }

    @Test
    void labelsFromBeforeTheFirstLookStartNothingUntilSetAgain() {
        var fresh = new World();
        fresh.storage.looks.clear();
        fresh.storage.rows.clear();
        fresh.tracker.label(1);
        fresh.advance(Duration.ofSeconds(1));
        fresh.look();
        assertTrue(fresh.intake.submitted.isEmpty());

        fresh.advance(Duration.ofSeconds(1));
        fresh.tracker.label(1);
        fresh.look();
        assertEquals(1, fresh.intake.submitted.size());
    }

    @Test
    void anUnknownAccountIsRefusedOnce() {
        world.tracker.label(1, new TrackerAccount("stranger", 7), "t", "d");

        assertEquals(List.of(RefusalReason.NOT_ALLOWED), world.look().refused());
        assertEquals(List.of(), world.look().refused());

        assertEquals(TrackedStatus.REFUSED, world.status(1));
        assertTrue(world.intake.submitted.isEmpty());
    }

    @Test
    void aUserWhoMayNotSubmitOrAProjectThatNeedsAReasonIsRefused() {
        world.intake.refusals.put("eve", IntentIntake.Refusal.NOT_ALLOWED);
        world.intake.refusals.put("ann", IntentIntake.Refusal.ITERATION_REQUIRED);
        world.tracker.label(1, EVE, "t", "d");
        world.tracker.label(2);

        world.look();

        assertEquals(RefusalReason.NOT_ALLOWED, world.row(1).refusal());
        assertEquals(RefusalReason.ITERATION_REQUIRED, world.row(2).refusal());
    }

    @Test
    void repositoriesThatCannotBeReadKeepTheIssueWaitingSilently() {
        world.intake.refusals.put("ann", IntentIntake.Refusal.UNAVAILABLE);
        world.tracker.label(1);
        world.look();

        assertEquals(TrackedStatus.WAITING, world.status(1));
        assertFalse(world.row(1).queued());

        world.intake.refusals.clear();
        seenAgain();
        assertEquals(TrackedStatus.STARTED, world.status(1));
    }

    @Test
    void anEditAfterTheLabelStartsNothing() {
        world.tracker.label(1);
        world.advance(Duration.ofSeconds(10));
        world.tracker.edit(1);

        world.look();

        assertEquals(RefusalReason.EDITED, world.row(1).refusal());
        assertTrue(world.intake.submitted.isEmpty());
    }

    @Test
    void anEditAfterTheStartChangesNothing() {
        world.tracker.label(1);
        world.look();
        world.advance(Duration.ofSeconds(10));
        world.tracker.edit(1);
        seenAgain();

        assertEquals(TrackedStatus.STARTED, world.status(1));
        assertEquals("Please", world.intake.submitted.values().iterator().next().description());
    }

    @Test
    void aLabelSetAgainDuringTheWorkStartsNoSecondWorkItemAlsoLater() {
        world.tracker.label(1);
        world.look();
        world.advance(Duration.ofSeconds(1));
        world.tracker.label(1);
        world.look();
        assertEquals(1, world.intake.submitted.size());

        world.set(world.intake.id("label-1"), WorkItemStatus.CANCELLED);
        world.report();
        seenAgain();

        assertEquals(1, world.intake.submitted.size());
    }

    @Test
    void afterTheWorkEndedASetLabelStartsNewWork() {
        world.tracker.label(1);
        world.look();
        world.set(world.intake.id("label-1"), WorkItemStatus.CANCELLED);
        world.advance(Duration.ofSeconds(1));
        world.tracker.label(1);
        // The end is not noted yet, so the label waits to be seen again.
        world.look();
        assertEquals(1, world.intake.submitted.size());

        world.report();
        seenAgain();
        assertEquals(2, world.intake.submitted.size());
    }

    @Test
    void workStartsOnlyUpToTheLimitAndTheRestWaitInTheOrderOfTheirLabels() {
        for (var number = 1; number <= 4; number++) {
            world.tracker.label(number);
            world.advance(Duration.ofSeconds(1));
        }

        assertEquals(2, world.look().started());
        assertTrue(world.row(3).queued());
        assertTrue(world.row(4).queued());

        // Blocked work does not count.
        world.set(world.intake.id("label-1"), WorkItemStatus.BLOCKED);
        seenAgain();
        assertEquals(TrackedStatus.STARTED, world.status(3));
        assertEquals(TrackedStatus.WAITING, world.status(4));

        world.set(world.intake.id("label-2"), WorkItemStatus.DONE);
        seenAgain();
        assertEquals(TrackedStatus.STARTED, world.status(4));
    }

    @Test
    void aWaitingIssueWhoseLabelIsRemovedDoesNotStart() {
        for (var number = 1; number <= 3; number++) {
            world.tracker.label(number);
        }
        world.look();
        world.tracker.unlabel(3);
        world.set(world.intake.id("label-1"), WorkItemStatus.DONE);

        seenAgain();

        assertEquals(TrackedStatus.WITHDRAWN, world.status(3));
        assertEquals(2, world.intake.submitted.size());
    }

    @Test
    void workThatStartedBeforeAStopIsNotCheckedAgain() {
        world.tracker.label(1);
        world.look();
        var row = world.row(1);
        // As if the factory had stopped before it noted the start.
        world.storage.rows.put(row.label(), dev.asf.issuetracking.core.domain.model.TrackedIssue.waiting(
                row.label(), "demo", 1, row.account(), row.labelledAt(), "ann"));
        world.advance(Duration.ofSeconds(1));
        world.tracker.edit(1);

        world.look();

        assertEquals(TrackedStatus.STARTED, world.status(1));
    }

    @Test
    void similarWorkIsKeptWithoutTheOwnOne() {
        var other = world.intake.id("other");
        world.intake.similar.add(other);
        world.intake.similar.add(world.intake.id("label-1"));
        world.tracker.label(1);
        world.look();

        assertEquals(List.of(other), world.row(1).similar());
    }
}
