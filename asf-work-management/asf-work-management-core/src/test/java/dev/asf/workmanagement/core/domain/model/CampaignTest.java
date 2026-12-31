package dev.asf.workmanagement.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.CampaignRefusal;
import dev.asf.workmanagement.core.CampaignRefusedException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CampaignTest {

    private static final SearchCriterion CRITERION = new SearchCriterion.Dependency("Maven", "a:b", "2.0");
    private static final CampaignLimits LIMITS = new CampaignLimits(3, 10, 30);

    private static Campaign.Description description(String instructions, List<String> criteria, String budget) {
        return new Campaign.Description(
                "Update b", instructions, criteria, CRITERION, Campaign.RequestedLimits.NONE,
                budget == null ? null : new BigDecimal(budget), null);
    }

    private static Campaign campaign() {
        return Campaign.create(
                UUID.randomUUID(),
                description("Do it", List.of("It is updated", "Tests pass"), "10"),
                LIMITS,
                List.of(CampaignMember.of("a", true), CampaignMember.of("b", true), CampaignMember.of("c", false)),
                "ops",
                Instant.EPOCH);
    }

    private static Campaign started() {
        var campaign = campaign();
        campaign.choose(Set.of("a", "b"), Set.of("a"));
        campaign.start("ops", Instant.EPOCH);
        return campaign;
    }

    private static void refused(String part, Runnable action) {
        var refusal = assertThrows(CampaignRefusedException.class, action::run).refusal();
        assertTrue(refusal.message().contains(part), refusal.message());
    }

    @Test
    void theFactoryGivesTheIdsOfTheCriteria() {
        assertEquals(
                List.of("C1", "C2"),
                campaign().brief().criteria().stream().map(Brief.Criterion::id).toList());
    }

    @Test
    void takesTheDefaultsOfTheLimitsThatNobodyNamedAndRefusesImpossibleOnes() {
        assertEquals(LIMITS, campaign().limits());
        var campaign = campaign();
        campaign.change(new Campaign.Description(
                "Update b", "Do it", List.of(), CRITERION, new Campaign.RequestedLimits(null, 2, null), null, null));
        assertEquals(new CampaignLimits(3, 2, 30), campaign.limits());

        refused("from 1 to 1000", () -> campaign.change(new Campaign.Description(
                "Update b", "Do it", List.of(), CRITERION, new Campaign.RequestedLimits(0, null, null), null, null)));
    }

    @Test
    void refusesAnOldRevision() {
        var campaign = campaign();
        var seen = campaign.revision();
        campaign.choose(Set.of("a"), Set.of("a"));

        refused("changed meanwhile", () -> campaign.requireRevision(seen));
    }

    @Test
    void cannotStartWithoutACriterionATargetOrAPilot() {
        var bare = Campaign.create(
                UUID.randomUUID(), description("Do it", List.of(), null), LIMITS,
                List.of(CampaignMember.of("a", true)), "ops", Instant.EPOCH);
        bare.choose(Set.of("a"), Set.of("a"));
        refused("acceptance criterion", () -> bare.start("ops", Instant.EPOCH));

        var campaign = campaign();
        refused("at least one repository", () -> campaign.start("ops", Instant.EPOCH));
        campaign.choose(Set.of("a"), Set.of());
        refused("pilot", () -> campaign.start("ops", Instant.EPOCH));
    }

    @Test
    void cannotChooseARepositoryWithoutPullRequests() {
        refused("does not deliver", () -> campaign().choose(Set.of("c"), Set.of()));
        refused("not a configured", () -> campaign().choose(Set.of("x"), Set.of()));
    }

    @Test
    void marksWhatTheSearchDidNotFindAsAddedByAPerson() {
        var campaign = campaign();
        campaign.record(campaign.repository("a").searched(new RepositorySearchState(
                SearchState.FOUND, null, List.of(), false, null, 1, null)));
        campaign.choose(Set.of("a", "b"), Set.of("a"));

        assertEquals(false, campaign.repository("a").byHand());
        assertEquals(true, campaign.repository("b").byHand());
    }

    @Test
    void onlyTheBudgetChangesAfterTheStart() {
        var campaign = started();

        refused("work already follows", () ->
                campaign.change(description("Something else", List.of("It is updated", "Tests pass"), "10")));
        campaign.change(description("Do it", List.of("It is updated", "Tests pass"), "20"));

        assertEquals(new BigDecimal("2E+1"), campaign.budgetUsd());
        refused("cannot be chosen again", () -> campaign.choose(Set.of("a"), Set.of("a")));
    }

    @Test
    void aChangedCriterionStartsAllSearchesAgain() {
        var campaign = campaign();
        campaign.record(campaign.repository("a").searched(new RepositorySearchState(
                SearchState.FOUND, null, List.of(), false, null, 1, null)));
        var revision = campaign.criterionRevision();

        campaign.change(new Campaign.Description(
                "Update b", "Do it", List.of("x"), new SearchCriterion.Text("needle", List.of()), null, null, null));

        assertEquals(revision + 1, campaign.criterionRevision());
        assertEquals(SearchState.WAITING, campaign.repository("a").search().state());
        assertEquals(SearchState.UNKNOWN, campaign.repository("c").search().state());
    }

    @Test
    void stopsAndResumesWithTheFailuresExcused() {
        var campaign = started();
        campaign.stop(StopCause.FAILURES, null, null, new Campaign.Figures(1, 1, BigDecimal.ONE));
        assertEquals(CampaignStatus.STOPPED, campaign.status());
        refused("Only a running", () ->
                campaign.stop(StopCause.PERSON, "ops", null, new Campaign.Figures(0, 0, BigDecimal.ZERO)));
        refused("why", () -> campaign.resume("ops", " ", BigDecimal.ONE, Set.of("a")));

        campaign.resume("ops", "We fixed the image", BigDecimal.ONE, Set.of("a"));

        assertEquals(CampaignStatus.RUNNING, campaign.status());
        assertTrue(campaign.repository("a").excused());
    }

    @Test
    void doesNotResumeWithAUsedUpBudget() {
        var campaign = started();
        campaign.stop(StopCause.BUDGET, null, null, new Campaign.Figures(0, 0, BigDecimal.TEN));

        refused("used up", () -> campaign.resume("ops", "go on", BigDecimal.TEN, Set.of()));
        campaign.change(description("Do it", List.of("It is updated", "Tests pass"), "11"));
        campaign.resume("ops", "go on", BigDecimal.TEN, Set.of());
    }

    @Test
    void leavesOutAWaitingRepositoryButNotAllOfThePilot() {
        var campaign = started();

        refused("tried first", () -> campaign.leaveOut("a", "ops"));
        campaign.leaveOut("b", "ops");
        assertTrue(campaign.repository("b").leftOut());
        refused("no repository", () -> campaign.leaveOut("b", "ops"));

        var other = started();
        other.record(other.repository("a").started(new WorkItemId(UUID.randomUUID())));
        refused("has started", () -> other.leaveOut("a", "ops"));
    }

    @Test
    void endedCampaignsAreFinal() {
        var campaign = started();
        campaign.end("ops", false);

        refused("has ended", () -> campaign.end("ops", false));
        refused("has ended", () -> campaign.change(description("Do it", List.of(), null)));
        assertEquals(CampaignStatus.ENDED, campaign.status());
    }

    @Test
    void refusesACriterionThatCannotBeSearchedFor() {
        assertThrows(IllegalArgumentException.class, () -> new SearchCriterion.Advisory("log4shell"));
        assertThrows(IllegalArgumentException.class, () -> new SearchCriterion.Dependency("pip", "x", ""));
        assertThrows(IllegalArgumentException.class, () -> new SearchCriterion.Text("a\nb", List.of()));
        new SearchCriterion.Advisory("CVE-2021-44228");
        new SearchCriterion.Advisory("GHSA-jfh8-c2jp-5v3q");
        assertEquals(CampaignRefusal.Reason.INVALID, assertThrows(
                        CampaignRefusedException.class,
                        () -> Campaign.create(
                                UUID.randomUUID(), description(" ", List.of(), null), LIMITS, List.of(), "ops",
                                Instant.EPOCH))
                .refusal().reason());
    }
}
