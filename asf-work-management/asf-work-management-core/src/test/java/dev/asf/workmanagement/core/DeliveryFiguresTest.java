package dev.asf.workmanagement.core;

import dev.asf.governance.api.MergeReview;
import dev.asf.workmanagement.core.DeliveryFigures.Judgement;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.DeliveryFigures.Contribution;
import dev.asf.workmanagement.core.DeliveryFigures.NoVerdict;
import dev.asf.workmanagement.core.DeliveryFigures.Reason;
import dev.asf.workmanagement.core.DeliveryFigures.Verdict;
import dev.asf.workmanagement.core.EndedChange.Ending;
import dev.asf.workmanagement.core.EndedChange.PullRequest;
import dev.asf.workmanagement.core.IterationReport.Cost;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** What each figure counts, and how it compares. */
class DeliveryFiguresTest {

    private static final Instant END = Instant.parse("2026-12-20T10:00:00Z");
    private static final PullRequest CLEAN = new PullRequest(Ending.MERGED, false, false, "url");
    private static final PullRequest CLOSED = new PullRequest(Ending.CLOSED, false, null, "url");

    private int ids;

    // ---- what counts

    @Test
    void aMergedPullRequestCountsInEveryFigure() {
        var merged = done(5, CLEAN, "2");

        var figures = of(merged);

        assertEquals(1, figures.leadTime().count());
        assertEquals(1, figures.acceptance().count());
        assertEquals(1, figures.cost().count());
        assertEquals(0, figures.cost().cameToNothing().count());
        for (var figure : DeliveryFigure.values()) {
            assertEquals(List.of(merged), behind(figure, merged), figure.name());
        }
    }

    @Test
    void workWithoutAPullRequestCountsOnlyInTheLeadTime() {
        var done = done(5, PullRequest.NONE, "2");

        var figures = of(done);

        assertEquals(Duration.ofHours(5), figures.leadTime().median());
        assertEquals(0, figures.acceptance().count());
        assertEquals(0, figures.acceptance().unknown());
        assertEquals(0, figures.cost().count());
        assertEquals(List.of(done), behind(DeliveryFigure.LEAD_TIME, done));
        assertEquals(List.of(), behind(DeliveryFigure.ACCEPTANCE, done));
        assertEquals(List.of(), behind(DeliveryFigure.COST, done));
    }

    @Test
    void aClosedPullRequestIsNotAcceptedAndItsCostStandsNextToTheAverage() {
        var closed = cancelled(CLOSED, "3");

        var figures = of(closed, done(1, CLEAN, "2"));

        assertEquals(1, figures.leadTime().count());
        assertEquals(2, figures.acceptance().count());
        assertEquals(1, figures.acceptance().accepted());
        assertEquals(0, new BigDecimal("0.5").compareTo(figures.acceptance().share()));
        assertEquals(0, new BigDecimal("2").compareTo(figures.cost().average()));
        assertEquals(1, figures.cost().cameToNothing().count());
        assertEquals(new BigDecimal("3"), figures.cost().cameToNothing().cost().usd());
        assertEquals(List.of(Reason.CLOSED), reasons(closed));
    }

    @Test
    void workThatWasCancelledOtherwiseOnlyStandsNextToTheAverage() {
        var figures = of(cancelled(PullRequest.NONE, "3"));

        assertEquals(0, figures.leadTime().count());
        assertEquals(0, figures.acceptance().count());
        assertEquals(0, figures.cost().count());
        assertEquals(1, figures.cost().cameToNothing().count());
        assertNull(figures.cost().average());
    }

    // ---- accepted without changes

    @Test
    void eachReasonIsEnoughNotToBeAccepted() {
        assertEquals(List.of(Reason.GATE), reasons(returnedAtGate(CLEAN)));
        assertEquals(List.of(Reason.REVIEW), reasons(done(1, new PullRequest(Ending.MERGED, true, false, "u"), "1")));
        assertEquals(List.of(Reason.COMMITS), reasons(done(1, new PullRequest(Ending.MERGED, false, true, "u"), "1")));
        assertEquals(
                List.of(Reason.GATE, Reason.REVIEW, Reason.COMMITS),
                reasons(returnedAtGate(new PullRequest(Ending.MERGED, true, true, "u"))));
        assertEquals(0, of(returnedAtGate(CLEAN)).acceptance().accepted());
        assertEquals(List.of(), reasons(done(1, CLEAN, "1")));
    }

    @Test
    void whatIsNotKnownIsLeftOutUnlessSomethingElseSpeaksAgainstIt() {
        var unknown = done(1, new PullRequest(Ending.MERGED, false, null, "u"), "1");
        var returned = returnedAtGate(new PullRequest(Ending.MERGED, false, null, "u"));

        var figures = of(unknown, returned, done(1, CLEAN, "1"));

        assertEquals(2, figures.acceptance().count());
        assertEquals(1, figures.acceptance().accepted());
        assertEquals(1, figures.acceptance().unknown());
        assertFalse(behind(DeliveryFigure.ACCEPTANCE, unknown, returned).contains(unknown));
        assertEquals(3, figures.cost().count());

        var onlyUnknown = of(unknown).acceptance();
        assertNull(onlyUnknown.share());
        assertEquals(1, onlyUnknown.unknown());
        assertEquals(NoVerdict.NO_DATA, onlyUnknown.change().reason());
    }

    // ---- the values

    @Test
    void theMedianIsTheMiddleOneOrTheMeanOfTheTwoInTheMiddle() {
        assertEquals(Duration.ofHours(3), of(done(100, CLEAN, "1"), done(1, CLEAN, "1"), done(3, CLEAN, "1"))
                .leadTime()
                .median());
        assertEquals(
                Duration.ofHours(4),
                of(done(100, CLEAN, "1"), done(1, CLEAN, "1"), done(3, CLEAN, "1"), done(5, CLEAN, "1"))
                        .leadTime()
                        .median());
    }

    @Test
    void theAverageCostTimesTheCountIsWhatWasSpent() {
        var cost = of(done(1, CLEAN, "1"), done(1, CLEAN, "2"), done(1, CLEAN, "6")).cost();

        assertEquals(3, cost.count());
        assertEquals(0, new BigDecimal("3").compareTo(cost.average()));
        assertTrue(cost.complete());
    }

    @Test
    void theListIsOrderedByTheEndTheLastFirst() {
        var changes = IntStream.range(0, 4).mapToObj(i -> endedAt(END.plusSeconds(i % 3))).toList();

        var listed = DeliveryFigures.behind(DeliveryFigure.LEAD_TIME, changes).stream()
                .map(one -> one.change().endedAt())
                .toList();

        assertEquals(List.of(END.plusSeconds(2), END.plusSeconds(1), END, END), listed);
    }

    // ---- compared with the period before

    @Test
    void withoutAnyDataNothingIsZero() {
        var figures = DeliveryFigures.of(List.of(), List.of());

        assertNull(figures.leadTime().median());
        assertNull(figures.acceptance().share());
        assertNull(figures.cost().average());
        assertEquals(NoVerdict.NO_DATA, figures.leadTime().change().reason());
        assertEquals(NoVerdict.NO_DATA, figures.acceptance().change().reason());
        assertEquals(NoVerdict.NO_DATA, figures.cost().change().reason());
        assertNull(figures.cost().change().verdict());
    }

    @Test
    void onlyOnePeriodWithDataGivesNoVerdict() {
        var some = List.of(done(1, CLEAN, "1"));

        var now = DeliveryFigures.of(some, List.of());
        assertEquals(NoVerdict.NO_PREVIOUS_DATA, now.leadTime().change().reason());
        assertEquals(NoVerdict.NO_PREVIOUS_DATA, now.acceptance().change().reason());
        assertEquals(NoVerdict.NO_PREVIOUS_DATA, now.cost().change().reason());
        assertNull(now.leadTime().change().previous());

        var before = DeliveryFigures.of(List.of(), some);
        assertEquals(NoVerdict.NO_DATA, before.leadTime().change().reason());
        assertEquals(Duration.ofHours(1), before.leadTime().change().previous());
    }

    @Test
    void lessTimeAHigherShareAndLessCostAreBetter() {
        var good = List.of(done(1, CLEAN, "1"));
        var bad = List.of(done(9, CLEAN, "9"), cancelled(CLOSED, "1"));

        var better = DeliveryFigures.of(good, bad);
        assertEquals(Verdict.BETTER, better.leadTime().change().verdict());
        assertEquals(Verdict.BETTER, better.acceptance().change().verdict());
        assertEquals(Verdict.BETTER, better.cost().change().verdict());
        assertNull(better.cost().change().reason());

        var worse = DeliveryFigures.of(bad, good);
        assertEquals(Verdict.WORSE, worse.leadTime().change().verdict());
        assertEquals(Verdict.WORSE, worse.acceptance().change().verdict());
        assertEquals(Verdict.WORSE, worse.cost().change().verdict());
    }

    @Test
    void equalValuesAreNeither() {
        var figures = DeliveryFigures.of(List.of(done(1, CLEAN, "1")), List.of(done(1, CLEAN, "1.000")));

        assertEquals(Verdict.EQUAL, figures.leadTime().change().verdict());
        assertEquals(Verdict.EQUAL, figures.acceptance().change().verdict());
        assertEquals(Verdict.EQUAL, figures.cost().change().verdict());
    }

    @Test
    void aModelWithoutAPriceInEitherPeriodGivesNoVerdictAboutTheCost() {
        var known = List.of(done(1, CLEAN, "1"));
        var bound = List.of(change(1, CLEAN, true, false, new Cost(new BigDecimal("5"), false), END));

        var now = DeliveryFigures.of(bound, known);
        assertFalse(now.cost().complete());
        assertEquals(NoVerdict.LOWER_BOUND, now.cost().change().reason());
        assertNull(now.cost().change().verdict());
        assertEquals(Verdict.EQUAL, now.leadTime().change().verdict());

        var before = DeliveryFigures.of(known, bound);
        assertTrue(before.cost().complete());
        assertEquals(NoVerdict.LOWER_BOUND, before.cost().change().reason());

        // What was cancelled is no part of the average.
        var nothing = change(1, PullRequest.NONE, false, false, new Cost(BigDecimal.ONE, false), END);
        var beside = DeliveryFigures.of(List.of(done(1, CLEAN, "1"), nothing), known);
        assertEquals(Verdict.EQUAL, beside.cost().change().verdict());
        assertFalse(beside.cost().cameToNothing().cost().complete());
    }

    // ---- helpers

    private static DeliveryFigures of(EndedChange... changes) {
        return DeliveryFigures.of(List.of(changes), List.of());
    }

    private static List<EndedChange> behind(DeliveryFigure figure, EndedChange... changes) {
        return DeliveryFigures.behind(figure, List.of(changes)).stream()
                .map(Contribution::change)
                .toList();
    }

    private static List<Reason> reasons(EndedChange change) {
        var found = DeliveryFigures.behind(DeliveryFigure.ACCEPTANCE, List.of(change)).getFirst();
        assertEquals(found.reasons().isEmpty(), found.accepted());
        return found.reasons();
    }

    private EndedChange done(int hours, PullRequest pullRequest, String usd) {
        return change(hours, pullRequest, true, false, new Cost(new BigDecimal(usd), true), END);
    }

    private EndedChange cancelled(PullRequest pullRequest, String usd) {
        return change(1, pullRequest, false, false, new Cost(new BigDecimal(usd), true), END);
    }

    private EndedChange returnedAtGate(PullRequest pullRequest) {
        return change(1, pullRequest, true, true, Cost.NONE, END);
    }

    private EndedChange endedAt(Instant end) {
        return change(1, CLEAN, true, false, Cost.NONE, end);
    }

    private EndedChange change(
            int hours, PullRequest pullRequest, boolean done, boolean returned, Cost cost, Instant end) {
        var id = new WorkItemId(new UUID(0, ++ids));
        return new EndedChange(
                new ChangeWork(id, "Work " + ids, "shop", "api", end.minus(Duration.ofHours(hours))),
                end, done, returned, pullRequest, cost);
    }

    @Test
    void aMergeOfTheFactoryCountsAsAcceptedOnlyOnceAReviewPassedIt() {
        var passed = done(1, byTheFactory(MergeReview.PASSED), "1");
        var waiting = done(1, byTheFactory(MergeReview.WAITING), "1");
        var defect = done(1, byTheFactory(MergeReview.DEFECT), "1");

        var acceptance = DeliveryFigures.of(List.of(passed, waiting, defect), List.of()).acceptance();

        assertEquals(2, acceptance.count());
        assertEquals(1, acceptance.accepted());
        assertEquals(1, acceptance.notReviewed());
        assertEquals(Judgement.ACCEPTED, DeliveryFigures.judgement(passed));
        assertEquals(Judgement.NOT_REVIEWED, DeliveryFigures.judgement(waiting));
        assertEquals(Judgement.CHANGED, DeliveryFigures.judgement(defect));
    }

    private static PullRequest byTheFactory(MergeReview review) {
        return new PullRequest(EndedChange.Ending.MERGED, false, false, "url", review);
    }

    @Test
    void theTimeToProductionIsThatOfWhatReachedItAndIsNotAvailableWithoutDeployments() {
        var merged = done(5, CLEAN, "2");
        var deployed = new EndedChange(
                merged.work(), merged.endedAt().plusSeconds(3600), true, false, merged.pullRequest(), merged.cost());

        var none = DeliveryFigures.of(List.of(merged), List.of());
        assertEquals(1, none.leadTime().count());
        assertEquals(0, none.timeToProduction().count());
        assertNull(none.timeToProduction().median());

        var figures = DeliveryFigures.of(List.of(merged), List.of(), List.of(deployed), List.of());
        assertEquals(merged.leadTime(), figures.leadTime().median());
        assertEquals(merged.leadTime().plusSeconds(3600), figures.timeToProduction().median());
        assertEquals(List.of(deployed), DeliveryFigures.behind(DeliveryFigure.TIME_TO_PRODUCTION, List.of(deployed))
                .stream()
                .map(DeliveryFigures.Contribution::change)
                .toList());
    }
}
