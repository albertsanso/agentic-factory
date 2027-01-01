package dev.asf.workmanagement.core.application.findoverview;

import dev.asf.governance.api.AutomaticMerges;
import dev.asf.governance.api.MergeDecision;
import dev.asf.governance.api.MergeReview;
import dev.asf.governance.api.MergeSamples;
import dev.asf.platform.kernel.RunId;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.api.WorkHistory;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.CampaignReader;
import dev.asf.workmanagement.core.CampaignStates;
import dev.asf.workmanagement.core.CampaignSummary;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import dev.asf.workmanagement.core.domain.model.CampaignMember;
import dev.asf.workmanagement.core.domain.model.SearchCriterion;
import dev.asf.workmanagement.core.domain.model.StopCause;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import dev.asf.workmanagement.core.ActiveIterations;
import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.BlockedWork;
import dev.asf.workmanagement.core.ChangeWork;
import dev.asf.workmanagement.core.FakePlanning;
import dev.asf.workmanagement.core.OpenCount;
import dev.asf.workmanagement.core.Overview;
import dev.asf.workmanagement.core.domain.model.WorkItemAction;
import dev.asf.workmanagement.core.domain.port.WorkFigures;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The blocked work that somebody can act on, the longest waiting first. */
class FindOverviewQueryHandlerTest {

    private static final Instant ARRIVED = Instant.parse("2026-12-01T10:00:00Z");

    /** Everybody sees everything; Ann and Bob may submit, and the auditor may not. */
    private final FakePlanning shop = new FakePlanning();
    private final List<BlockedWork> blocked = new ArrayList<>();
    private final Map<WorkItemId, Instant> times = new HashMap<>();
    private final List<Campaign> campaigns = new ArrayList<>();

    @Test
    void showsTheCampaignsThatRunOrAreStoppedToWhoSeesEveryProject() {
        var running = campaign("Running");
        running.start("ann", ARRIVED);
        var stopped = campaign("Stopped");
        stopped.start("ann", ARRIVED);
        stopped.stop(StopCause.PERSON, "ann", null, new Campaign.Figures(0, 0, BigDecimal.ZERO));
        campaign("Preparing");

        var found = overview("auditor").campaigns();

        assertEquals(List.of("Stopped", "Running"), found.stream().map(CampaignSummary::title).toList());
        assertEquals(1, found.getFirst().waiting());
        assertEquals(StopCause.PERSON, found.getFirst().stopCause());
        assertEquals(List.of(), overview("requester").campaigns());
    }

    private Campaign campaign(String title) {
        var campaign = Campaign.create(
                UUID.randomUUID(),
                new Campaign.Description(
                        title, "Do it", List.of("Done"), new SearchCriterion.Text("x", List.of()), null, null, null),
                new CampaignLimits(1, 1, 30),
                List.of(CampaignMember.of("api", true)),
                "ann",
                ARRIVED);
        campaign.choose(Set.of("api"), Set.of("api"));
        campaigns.add(0, campaign);
        return campaign;
    }

    /** What waits for the review of "owner", who is the only code owner here but the requester. */
    private final List<MergeSamples.Pending> waitingReviews = new java.util.ArrayList<>();

    private AutomaticMerges.Stop stopped;

    @Test
    void namesTheReviewsThatTheCallerCanGiveAndTheStopToThoseWhoSeeEverything() {
        var id = new WorkItemId(UUID.randomUUID());
        waitingReviews.add(new MergeSamples.Pending(id, ARRIVED));
        stopped = new AutomaticMerges.Stop("guard", ARRIVED);

        assertEquals(List.of(id), overview("owner").reviews().stream().map(one -> one.work().id()).toList());
        assertEquals(ARRIVED, overview("owner").reviews().getFirst().since());
        assertEquals(List.of(), overview("requester").reviews());
        assertNull(overview("requester").stop());
        for (var everything : List.of("ann", "auditor")) {
            assertEquals(new Overview.AutomaticStop("guard", ARRIVED), overview(everything).stop());
        }
        stopped = null;
        assertNull(overview("auditor").stop());
    }

    @Test
    void anAuditorCanActOnNothing() {
        blocked(ARRIVED.plusSeconds(60));

        assertEquals(new Overview.Blocked(0, List.of()), overview("auditor").blocked());
        assertEquals(1, overview("ann").blocked().count());
    }

    @Test
    void namesTheTwentyThatWaitTheLongestAndCountsAll() {
        for (int i = 25; i > 0; i--) {
            blocked(ARRIVED.plusSeconds(i));
        }

        var found = overview("ann").blocked();

        assertEquals(25, found.count());
        assertEquals(20, found.longest().size());
        assertEquals(ARRIVED.plusSeconds(1), found.longest().getFirst().since());
        assertEquals(ARRIVED.plusSeconds(20), found.longest().getLast().since());
    }

    @Test
    void workThatWasBlockedBeforeTheJournalWaitsSinceItsIntentAndSaysSo() {
        var later = blocked(ARRIVED.plusSeconds(60));
        var before = blocked(null);

        var found = overview("ann").blocked().longest();

        assertEquals(List.of(before, later), found.stream().map(one -> one.work().id()).toList());
        assertEquals(ARRIVED, found.getFirst().since());
        assertFalse(found.getFirst().exact());
        assertTrue(found.getLast().exact());
    }

    private WorkItemId blocked(Instant since) {
        var id = new WorkItemId(UUID.randomUUID());
        blocked.add(new BlockedWork(
                id, "Work", "shop", "api", "test", "Why?", ARRIVED,
                Set.of(WorkItemAction.ANSWER, WorkItemAction.RETRY, WorkItemAction.CANCEL)));
        if (since != null) {
            times.put(id, since);
        }
        return id;
    }

    private Overview overview(String user) {
        var history = new WorkHistory() {
            @Override
            public List<EndedWork> ended(Instant from, Instant until) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<EndedWork> ended(Collection<WorkItemId> workItemIds) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Map<WorkItemId, Integer> reworkRounds(Collection<WorkItemId> workItemIds) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Map<WorkItemId, Instant> lastBlocked(Collection<WorkItemId> workItemIds) {
                return times;
            }
        };
        var workItems = new WorkFigures() {

        @Override
        public java.util.Set<dev.asf.platform.kernel.WorkItemId> following(
                String workflow, java.util.Collection<dev.asf.platform.kernel.WorkItemId> workItemIds) {
            throw new UnsupportedOperationException();
        }
            @Override
            public List<ChangeWork> changes(Collection<WorkItemId> workItemIds, Optional<Set<String>> projects) {
                return workItemIds.stream()
                        .map(id -> new ChangeWork(id, "Merged work", "shop", "api", ARRIVED))
                        .toList();
            }

            @Override
            public List<OpenCount> open(Optional<Set<String>> projects) {
                return List.of();
            }

            @Override
            public List<BlockedWork> blocked(Optional<Set<String>> projects) {
                return blocked;
            }
        };
        // A requester sees only their projects; the others here see all of them.
        var projects = (Projects) Proxy.newProxyInstance(
                Projects.class.getClassLoader(), new Class<?>[] {Projects.class},
                (_, method, arguments) -> method.getName().equals("accessOf") && arguments[0].equals("requester")
                        ? new ProjectAccess(false, Set.of("shop"))
                        : method.invoke(shop.projectApi, arguments));
        var stored = (CampaignRepository) Proxy.newProxyInstance(
                CampaignRepository.class.getClassLoader(), new Class<?>[] {CampaignRepository.class},
                (_, method, _) -> {
                    assertEquals("findAll", method.getName());
                    return campaigns;
                });
        var reader = new CampaignReader(new CampaignStates(null, null, projects, null), projects, null);
        var samples = new MergeSamples() {
            @Override
            public Map<WorkItemId, MergeReview> of(Collection<WorkItemId> workItemIds) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Pending> waitingFor(String who) {
                return who.equals("owner") ? waitingReviews : List.of();
            }
        };
        var merges = new AutomaticMerges() {
            @Override
            public MergeDecision decide(WorkItemId workItemId, RunId runId, String changeDigest) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<Stop> stop() {
                return Optional.ofNullable(stopped);
            }
        };
        return new FindOverviewQueryHandler(
                        workItems, shop.workflowApi, projects, history,
                        new ActiveIterations(shop, new Backlogs(shop, shop)), stored, reader, samples, merges)
                .handle(new FindOverviewQuery(user, Set.of()))
                .getResponse();
    }
}
