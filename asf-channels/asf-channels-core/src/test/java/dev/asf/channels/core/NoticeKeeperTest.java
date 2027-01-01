package dev.asf.channels.core;

import static dev.asf.channels.core.World.GATE;
import static dev.asf.channels.core.World.WORK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.channels.core.domain.model.Contact;
import dev.asf.channels.core.domain.model.BudgetSpent;
import dev.asf.channels.core.domain.model.MessageContent;
import dev.asf.channels.core.domain.model.Notice;
import dev.asf.channels.core.domain.model.WorkResult;
import dev.asf.governance.api.BudgetScope;
import dev.asf.governance.api.GateDecisions;
import dev.asf.workmanagement.api.WorkItemStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The scenarios of the spec {@code notifications} that the keeper decides. */
class NoticeKeeperTest {

    private final World world = new World();

    private void openGate() {
        world.record(Notice.gate(WORK, GATE, world.now));
        world.sweep();
    }

    private Notice blocked() {
        world.status = WorkItemStatus.BLOCKED;
        var notice = Notice.blocked(WORK, world.now);
        world.record(notice);
        return notice;
    }

    private void budget(BudgetScope scope, String budgetUsd) {
        world.record(Notice.budget(
                WORK, new BudgetSpent(scope, new BigDecimal(budgetUsd), new BigDecimal("7.5")), world.now));
    }

    private void brokenBranch(String author) {
        world.status = WorkItemStatus.DONE;
        world.record(Notice.brokenBranch(
                WORK, "0123456789abcdef", author, "https://example.test/commit/1", world.now));
        world.sweep();
        world.sweep();
    }

    private void regressed() {
        world.record(Notice.regression(UUID.randomUUID(), world.now));
        world.sweep();
        world.sweep();
    }

    @Test
    void thoseOnCallAreToldOnceOfARegression() {
        world.onCall.add("cora");

        regressed();

        assertEquals(List.of("A deployment to production made things worse"), world.headlines("cora"));
        assertTrue(world.to("olga").isEmpty());
        assertTrue(world.to("cora").getFirst().facts().contains("errors: 1.0 before, 2.0 after"));
    }

    @Test
    void theOperatorsAreToldOfARegressionWhenNobodyIsOnCall() {
        regressed();

        assertEquals(1, world.to("olga").size());
        assertTrue(world.to("cora").isEmpty());
    }

    @Test
    void theAuthorOfTheBrokenCommitIsToldOnceAndTheOperatorsAreNot() {
        world.contacts.put("cora", new Contact("cora", "U-cora", false, "cora-gh"));

        brokenBranch("cora-gh");

        assertEquals(List.of("A base branch is broken"), world.headlines("cora"));
        assertTrue(world.to("olga").isEmpty());
        var message = world.to("cora").getFirst();
        assertTrue(message.facts().contains("Commit: 0123456789ab"), message.facts().toString());
    }

    @Test
    void theOperatorsAreToldWhenTheAuthorIsUnknownOrCannotBeReached() {
        world.contacts.put("cora", new Contact("cora", "U-cora", false, "cora-gh"));
        world.withoutAccess.add("cora");

        brokenBranch("cora-gh");

        assertEquals(List.of("A base branch is broken"), world.headlines("olga"));
        assertTrue(world.to("cora").isEmpty());
    }

    @Test
    void blockedWorkOfTheFactoryGoesToTheOperators() {
        world.requester = "factory";

        blocked();
        world.sweep();

        assertEquals(List.of("Your work is blocked"), world.headlines("olga"));
        assertTrue(world.to("ann").isEmpty());
    }

    @Test
    void tellsEachPersonWhoCanDecideOnce() {
        openGate();
        world.sweep();

        assertEquals(List.of("A change waits for your approval"), world.headlines("cora"));
        assertEquals(List.of("A change waits for your approval"), world.headlines("sam"));
        assertTrue(world.to("ann").isEmpty());
        assertTrue(world.to("olga").isEmpty());
        var decide = world.to("cora").getFirst().decide();
        assertEquals(new MessageContent.Decide(GATE, "digest"), decide);
        assertEquals(List.of("sent GATE", "sent GATE"), world.metered);
    }

    @Test
    void anApproverWhoIsNamedLaterIsToldToo() {
        world.deciders.remove("sam");
        openGate();

        world.deciders.add("sam");
        world.sweep();

        assertEquals(1, world.to("sam").size());
        assertEquals(1, world.to("cora").size());
    }

    @Test
    void theOperatorsAreToldAtOnceWhenNobodyCanBeReached() {
        world.deciders.clear();
        openGate();

        assertEquals(List.of("A change is waiting for somebody else to approve it"), world.headlines("olga"));
        assertNull(world.to("olga").getFirst().decide());
    }

    @Test
    void whoRefusesMessagesForGoodCountsAsNotReachable() {
        world.failure = ChatFailure.permanent("account_inactive");
        openGate();
        world.failure = null;
        world.sweep();

        assertEquals(1, world.to("olga").size());
        assertTrue(world.metered.contains("failed GATE"));
    }

    @Test
    void theMessagesOfAllSayHowTheGateWasDecided() {
        openGate();

        world.gateStatus = GateDecisions.Status.APPROVED;
        world.decisions.add(new GateDecisions.Decision("code-owner", "cora", true, world.now));
        world.sweep();

        assertEquals(List.of("Approved by cora"), world.headlines("cora"));
        assertEquals(List.of("Approved by cora"), world.headlines("sam"));
        assertNull(world.to("sam").getFirst().decide());
        assertTrue(world.only().settled());
    }

    @Test
    void aWithdrawnGateNeedsNobody() {
        openGate();

        world.gateStatus = GateDecisions.Status.WITHDRAWN;
        world.sweep();

        assertEquals(List.of("No decision is needed any more"), world.headlines("cora"));
        assertNull(world.to("cora").getFirst().decide());
    }

    @Test
    void whoCanNoLongerDecideLosesTheButtons() {
        openGate();

        world.deciders.remove("sam");
        world.sweep();

        assertEquals(List.of("This no longer needs you"), world.headlines("sam"));
        assertNull(world.to("sam").getFirst().decide());
        assertNotNull(world.to("cora").getFirst().decide());
    }

    @Test
    void nothingAboutTheWorkStaysWithSomebodyWhoLostAccess() {
        openGate();

        world.withoutAccess.add("sam");
        world.sweep();

        var content = world.to("sam").getFirst();
        assertEquals(NoticeText.nothing(), content);
        assertNull(content.title());
        assertTrue(content.links().isEmpty());
    }

    @Test
    void remindsOnceAndThenTellsTheOperatorsOnce() {
        openGate();

        world.later(World.REMINDER);
        world.sweep();
        world.sweep();
        assertEquals(2, world.to("cora").size());
        assertEquals("Reminder: a change still waits for your approval", world.headlines("cora").get(1));
        assertNotNull(world.to("cora").get(1).decide());
        assertTrue(world.to("olga").isEmpty());

        world.later(World.REMINDER);
        world.sweep();
        world.later(World.REMINDER);
        world.sweep();
        assertEquals(2, world.to("cora").size());
        assertEquals(1, world.to("olga").size());
        assertNull(world.to("olga").getFirst().decide());
    }

    @Test
    void anOperatorWhoCanDecideGetsTheButtons() {
        world.person("sam", true);
        openGate();

        world.later(World.REMINDER.multipliedBy(2));
        world.sweep();

        assertNotNull(world.to("sam").getLast().decide());
        assertNull(world.to("olga").getFirst().decide());
    }

    @Test
    void noReminderForAGateThatWasDecidedInTime() {
        openGate();
        world.gateStatus = GateDecisions.Status.APPROVED;
        world.sweep();

        world.later(World.REMINDER.multipliedBy(3));
        world.sweep();

        assertEquals(1, world.to("cora").size());
        assertTrue(world.to("olga").isEmpty());
    }

    @Test
    void tellsTheRequesterThatTheirWorkIsBlockedAndLaterThatItGoesOn() {
        world.blockedReason = "The agent asks: which SECRET table?";
        blocked();
        world.sweep();

        assertEquals(List.of("Your work is blocked"), world.headlines("ann"));
        assertFalse(world.to("ann").toString().contains("SECRET"));
        assertTrue(world.to("ann").getFirst().facts().contains("Stage: implement"));

        world.status = WorkItemStatus.IN_PROGRESS;
        world.sweep();
        assertEquals(List.of("No action is needed any more"), world.headlines("ann"));
    }

    @Test
    void workThatIsBlockedAgainIsAnotherMessageAndARepeatedEventIsNot() {
        var first = blocked();
        world.sweep();
        world.record(Notice.blocked(WORK, world.now));
        world.sweep();
        assertEquals(1, world.to("ann").size());

        world.status = WorkItemStatus.IN_PROGRESS;
        world.sweep();
        blocked();
        world.sweep();

        assertEquals(2, world.to("ann").size());
        assertTrue(first.ended());
    }

    @Test
    void aBlockThatIsOverWhenItsEventArrivesSendsNothing() {
        world.record(Notice.blocked(WORK, world.now));
        world.status = WorkItemStatus.IN_PROGRESS;
        world.sweep();

        assertEquals(0, world.calls);
        assertTrue(world.only().settled());
    }

    @Test
    void severalTasksThatUseUpTheirBudgetsAreOneMessageToEachOperator() {
        world.status = WorkItemStatus.IN_PROGRESS;
        budget(BudgetScope.RUN, "6");
        world.sweep();
        budget(BudgetScope.RUN, "6");
        budget(BudgetScope.WORK_ITEM, "40");
        world.sweep();

        assertEquals(1, world.to("olga").size());
        assertTrue(world.to("olga").getFirst().facts().contains("Budget of the work item: $40.00, spent: $7.50"));
        assertTrue(world.to("ann").isEmpty());
    }

    @Test
    void aBudgetNoticeWaitsForTheBlockAndEndsWithIt() {
        world.status = WorkItemStatus.IN_PROGRESS;
        budget(BudgetScope.WORK_ITEM, "40");
        world.sweep();
        world.later(Duration.ofMinutes(9));
        world.sweep();
        assertEquals(List.of("A budget is used up"), world.headlines("olga"));

        world.status = WorkItemStatus.BLOCKED;
        world.sweep();
        world.later(Duration.ofHours(5));
        world.sweep();
        assertEquals(List.of("A budget is used up"), world.headlines("olga"));

        world.status = WorkItemStatus.IN_PROGRESS;
        world.sweep();
        assertEquals(List.of("No action is needed any more"), world.headlines("olga"));
    }

    @Test
    void aBudgetNoticeWithoutABlockEnds() {
        world.status = WorkItemStatus.IN_PROGRESS;
        budget(BudgetScope.RUN, "6");
        world.sweep();
        world.later(Duration.ofMinutes(11));
        world.sweep();

        assertEquals(List.of("No action is needed any more"), world.headlines("olga"));
        assertTrue(world.only().settled());
    }

    @Test
    void nothingIsSentAboutAWorkItemThatDoesNotExist() {
        world.workExists = false;
        budget(BudgetScope.RUN, "6");
        world.sweep();

        assertEquals(0, world.calls);
        assertTrue(world.only().settled());
    }

    @Test
    void noMessageOfAnyKindGoesToSomebodyWithoutAccess() {
        world.withoutAccess.addAll(List.of("ann", "cora", "sam", "olga"));
        openGate();
        blocked();
        budget(BudgetScope.WORK_ITEM, "40");
        world.record(Notice.result(WORK, WorkResult.DONE, null, world.now));
        world.sweep();
        world.later(World.REMINDER.multipliedBy(3));
        world.sweep();

        assertEquals(0, world.calls);
    }

    @Test
    void aReaderWhoLostAccessGetsNoReminder() {
        openGate();
        world.withoutAccess.add("sam");

        world.later(World.REMINDER);
        world.sweep();

        assertEquals(1, world.to("sam").size());
        assertEquals(2, world.to("cora").size());
    }

    @Test
    void tellsTheResultOnce() {
        world.status = WorkItemStatus.IN_REVIEW;
        world.record(Notice.result(WORK, WorkResult.PULL_REQUEST_OPENED, "https://git.example/pull/7", world.now));
        world.sweep();
        world.record(Notice.result(WORK, WorkResult.PULL_REQUEST_OPENED, "https://git.example/pull/7", world.now));
        world.sweep();

        assertEquals(List.of("A pull request is open for your work"), world.headlines("ann"));
        assertEquals(
                "https://git.example/pull/7",
                world.to("ann").getFirst().links().getFirst().url());
        assertEquals(1, world.notices.size());
    }

    @Test
    void sendsWhatIsStillTrueAfterAnOutage() {
        world.failure = ChatFailure.temporary("unreachable");
        openGate();
        blocked();
        world.sweep();

        world.failure = null;
        world.status = WorkItemStatus.AWAITING_APPROVAL;
        world.gateStatus = GateDecisions.Status.APPROVED;
        world.later(Duration.ofMinutes(10));
        world.sweep();

        assertTrue(world.messages.isEmpty());
        assertTrue(world.notices.values().stream().allMatch(Notice::settled));
    }

    @Test
    void waitsAsLongAsTheChatSystemAsksAndThenTriesAgain() {
        world.failure = ChatFailure.temporary("ratelimited", Duration.ofSeconds(30));
        openGate();
        var calls = world.calls;
        world.failure = null;
        world.later(Duration.ofSeconds(29));
        world.sweep();
        assertEquals(calls, world.calls);

        world.later(Duration.ofSeconds(1));
        world.sweep();
        assertEquals(1, world.to("cora").size());
    }

    @Test
    void givesUpAResultAfterADay() {
        world.failure = ChatFailure.temporary("unreachable");
        world.record(Notice.result(WORK, WorkResult.DONE, null, world.now));
        world.sweep();
        world.later(Duration.ofHours(25));
        world.sweep();

        assertEquals(List.of("failed RESULT"), world.metered);
        assertTrue(world.only().settled());
    }

    @Test
    void aChangeOfAMessageThatIsRefusedForGoodIsNotTriedForever() {
        openGate();
        world.gateStatus = GateDecisions.Status.APPROVED;
        world.failure = ChatFailure.permanent("message_not_found");
        world.sweep();

        assertTrue(world.only().settled());
    }

    @Test
    void theClockOfTheNoticeIsThatOfTheTest() {
        openGate();

        assertEquals(Instant.parse("2026-03-02T10:00:00Z"), world.only().messages().getFirst().sentAt());
    }

    private void submittedRelease() {
        world.record(Notice.release("default", 3, world.now));
        world.sweep();
    }

    @Test
    void eachPersonWhoCanSignAReleaseGetsOneMessage() {
        submittedRelease();
        world.sweep();

        assertEquals(List.of("A release waits for your approval"), world.headlines("cora"));
        assertEquals(List.of("A release waits for your approval"), world.headlines("sam"));
        // Somebody who made a statement is no decider.
        assertTrue(world.to("ann").isEmpty());
        assertTrue(world.to("olga").isEmpty());
    }

    @Test
    void aReleaseThatWaitsNoLongerSaysSoInItsMessages() {
        submittedRelease();

        world.releaseWaits = false;
        world.sweep();

        assertEquals(List.of("This release no longer waits for approval"), world.headlines("cora"));
        assertTrue(world.only().settled());
    }

    @Test
    void aReleaseThatWaitsIsRemindedOfAndThenEscalated() {
        submittedRelease();

        world.later(World.REMINDER);
        world.sweep();
        assertEquals(2, world.to("cora").size());
        assertEquals("Reminder: a release still waits for your approval", world.headlines("cora").getLast());
        assertTrue(world.to("olga").isEmpty());

        world.later(World.REMINDER);
        world.sweep();
        assertEquals(List.of("A release is waiting for somebody else to approve it"), world.headlines("olga"));
    }

    @Test
    void operatorsHearOfAReleaseThatNobodyCanBeAskedAbout() {
        world.releaseDeciders.clear();

        submittedRelease();

        assertEquals(List.of("A release is waiting for somebody else to approve it"), world.headlines("olga"));
    }
}
