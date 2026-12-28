package dev.asf.workmanagement.core.application.findoverview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.api.WorkHistory;
import dev.asf.platform.kernel.WorkItemId;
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
                throw new UnsupportedOperationException();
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
        return new FindOverviewQueryHandler(
                        workItems, shop.workflowApi, shop.projectApi, history,
                        new ActiveIterations(shop, new Backlogs(shop, shop)))
                .handle(new FindOverviewQuery(user, Set.of()))
                .getResponse();
    }
}
