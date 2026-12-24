package dev.asf.workmanagement.core.application.finddeliveryfigures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.PullRequestOutcome;
import dev.asf.governance.api.GateRecords;
import dev.asf.governance.api.WorkHistory;
import dev.asf.governance.api.WorkHistory.EndedWork;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.BlockedWork;
import dev.asf.workmanagement.core.ChangeWork;
import dev.asf.workmanagement.core.DeliveryFigure;
import dev.asf.workmanagement.core.DeliveryFigures;
import dev.asf.workmanagement.core.DeliveryFigures.Contribution;
import dev.asf.workmanagement.core.EndedChanges;
import dev.asf.workmanagement.core.OpenCount;
import dev.asf.workmanagement.core.Period;
import dev.asf.workmanagement.core.application.findfigurework.FindFigureWorkQuery;
import dev.asf.workmanagement.core.application.findfigurework.FindFigureWorkQueryHandler;
import dev.asf.workmanagement.core.domain.port.WorkFigures;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Which work the figures and the lists behind them rest on, and how often the other contexts are asked. */
class FindDeliveryFiguresQueryHandlerTest {

    private static final Instant UNTIL = Instant.parse("2026-12-24T10:00:00Z");
    private static final Period WEEK = new Period(7, UNTIL);

    /** One work item, whose end is {@code daysAgo}. */
    private record Row(ChangeWork work, Instant endedAt, boolean review) {}

    private final List<Row> rows = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();
    private final Set<WorkItemId> returned = new HashSet<>();

    private final EndedChanges changes = new EndedChanges(
            answering(Projects.class, "accessOf", arguments -> arguments[0].equals("ops")
                    ? ProjectAccess.EVERY
                    : new ProjectAccess(false, Set.of("default", "shop"))),
            new History(),
            new Rows(),
            new GateRecords() {
                @Override
                public Optional<dev.asf.governance.api.GateRecord> find(WorkItemId workItemId) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public Set<WorkItemId> returned(Collection<WorkItemId> workItemIds) {
                    asked.add("gates");
                    return returned;
                }
            },
            answering(ChangeDeliveryApi.class, "outcomes", arguments -> ((Collection<?>) arguments[0]).stream()
                    .collect(Collectors.toMap(
                            Function.identity(),
                            _ -> new PullRequestOutcome(PullRequestOutcome.Ending.MERGED, false, false, "url")))),
            answering(RunCosts.class, "ofWorkItems", arguments -> ((Collection<?>) arguments[0]).stream()
                    .collect(Collectors.toMap(Function.identity(), _ -> new RunCosts.Cost(BigDecimal.TWO, true)))));

    @Test
    void aMemberSeesTheirProjectAndTheDefaultOne() {
        work("shop", 1);
        work("default", 1);
        work("other", 1);

        assertEquals(2, figures("ann").leadTime().count());
        assertEquals(3, figures("ops").leadTime().count());
        assertEquals(1, figures("ann", "shop").leadTime().count());
        assertEquals(2, listed("ann", DeliveryFigure.COST).size());
    }

    @Test
    void aProjectOfOthersAnswersAsOneThatDoesNotExist() {
        work("shop", 1);
        work("other", 1);

        assertEquals(figures("ann", "nowhere"), figures("ann", "other"));
        assertEquals(0, figures("ann", "other").leadTime().count());
        assertEquals(List.of(), listed("ann", DeliveryFigure.LEAD_TIME, "other"));
        // Next to one that they may see, it adds nothing.
        assertEquals(figures("ann", "shop"), figures("ann", "shop", "other"));
    }

    @Test
    void aReviewOfAPullRequestIsNotCounted() {
        work("shop", 1);
        rows.add(new Row(change("shop", 1), UNTIL.minus(Duration.ofDays(1)), true));

        assertEquals(1, figures("ann").leadTime().count());
        assertEquals(1, listed("ann", DeliveryFigure.ACCEPTANCE).size());
    }

    @Test
    void theListIsTheOneBehindTheFigureAndThePeriodBeforeIsOnlyCompared() {
        var now = work("shop", 1);
        returned.add(work("shop", 6));
        var before = work("shop", 8);
        work("shop", 15);

        var figures = figures("ann");

        assertEquals(2, figures.acceptance().count());
        assertEquals(1, figures.acceptance().accepted());
        assertEquals(DeliveryFigures.Verdict.WORSE, figures.acceptance().change().verdict());
        var listed = listed("ann", DeliveryFigure.ACCEPTANCE);
        assertEquals(List.of(now, returned.iterator().next()), listed.stream()
                .map(one -> one.change().work().id())
                .toList());
        assertEquals(1, listed.stream().filter(Contribution::accepted).count());
        assertEquals(false, listed.stream().anyMatch(one -> one.change().work().id().equals(before)));
    }

    @Test
    void aPeriodStartsWithItsFirstMomentAndEndsBeforeItsLast() {
        work("shop", 7);
        work("shop", 0);

        assertEquals(1, figures("ann").leadTime().count());
        assertNull(figures("ann").leadTime().change().previous());
    }

    @Test
    void eachContextIsAskedOnceForAHundredWorkItems() {
        for (int i = 0; i < 100; i++) {
            work("shop", i % 14);
        }
        asked.clear();

        figures("ann");
        assertEquals(List.of("accessOf", "history", "work", "gates", "outcomes", "ofWorkItems"), asked);

        asked.clear();
        listed("ann", DeliveryFigure.COST);
        assertEquals(List.of("accessOf", "history", "work", "gates", "outcomes", "ofWorkItems"), asked);
    }

    // ---- helpers

    private DeliveryFigures figures(String user, String... projects) {
        return new FindDeliveryFiguresQueryHandler(changes)
                .handle(new FindDeliveryFiguresQuery(user, Set.of(projects), WEEK))
                .getResponse();
    }

    private List<Contribution> listed(String user, DeliveryFigure figure, String... projects) {
        return new FindFigureWorkQueryHandler(changes)
                .handle(new FindFigureWorkQuery(user, Set.of(projects), WEEK, figure))
                .getResponse();
    }

    private WorkItemId work(String project, int daysAgo) {
        var work = change(project, daysAgo);
        rows.add(new Row(work, UNTIL.minus(Duration.ofDays(daysAgo)), false));
        return work.id();
    }

    private static ChangeWork change(String project, int daysAgo) {
        return new ChangeWork(
                new WorkItemId(UUID.randomUUID()), "Work", project, "api", UNTIL.minus(Duration.ofDays(daysAgo + 1)));
    }

    @SuppressWarnings("unchecked")
    private <T> T answering(Class<T> type, String method, Function<Object[], Object> answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (_, called, arguments) -> {
            assertEquals(method, called.getName());
            asked.add(method);
            return answer.apply(arguments);
        });
    }

    private class History implements WorkHistory {

        @Override
        public List<EndedWork> ended(Instant from, Instant until) {
            asked.add("history");
            return rows.stream()
                    .filter(row -> !row.endedAt().isBefore(from) && row.endedAt().isBefore(until))
                    .map(row -> new EndedWork(row.work().id(), row.endedAt(), true))
                    .toList();
        }

        @Override
        public Map<WorkItemId, Instant> lastBlocked(Collection<WorkItemId> workItemIds) {
            throw new UnsupportedOperationException();
        }
    }

    private class Rows implements WorkFigures {

        @Override
        public List<ChangeWork> changes(Collection<WorkItemId> workItemIds, Optional<Set<String>> projects) {
            asked.add("work");
            return rows.stream()
                    .filter(row -> !row.review())
                    .map(Row::work)
                    .filter(work -> workItemIds.contains(work.id()))
                    .filter(work -> projects.isEmpty() || projects.get().contains(work.project()))
                    .toList();
        }

        @Override
        public List<OpenCount> open(Optional<Set<String>> projects) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<BlockedWork> blocked(Optional<Set<String>> projects) {
            throw new UnsupportedOperationException();
        }
    }
}
