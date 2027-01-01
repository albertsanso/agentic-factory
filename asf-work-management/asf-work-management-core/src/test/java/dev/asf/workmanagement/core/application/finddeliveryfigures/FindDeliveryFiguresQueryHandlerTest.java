package dev.asf.workmanagement.core.application.finddeliveryfigures;

import dev.asf.governance.api.MergeReview;
import dev.asf.governance.api.MergeSamples;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import dev.asf.workmanagement.core.DeliveryFigures.Judgement;
import dev.asf.workmanagement.core.EndedChanges;
import dev.asf.workmanagement.core.OpenCount;
import dev.asf.workmanagement.core.Period;
import dev.asf.workmanagement.core.application.findfigurework.FindFigureWorkQuery;
import dev.asf.workmanagement.core.application.findfigurework.FindFigureWorkQueryHandler;
import dev.asf.workmanagement.core.WorkResult;
import dev.asf.workmanagement.core.WorkResult.State;
import dev.asf.workmanagement.core.application.findworkoutcomes.FindWorkOutcomesQuery;
import dev.asf.workmanagement.core.application.findworkoutcomes.FindWorkOutcomesQueryHandler;
import dev.asf.workmanagement.core.domain.port.WorkFigures;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import dev.asf.workmanagement.core.domain.port.ProductionRepository;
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
    private final Set<WorkItemId> cancelled = new HashSet<>();
    private final Map<WorkItemId, Integer> rounds = new HashMap<>();
    /** How a pull request ended, if not merged without anything. */
    private final Map<WorkItemId, PullRequestOutcome> outcomes = new HashMap<>();

    private final Map<WorkItemId, MergeReview> reviews = new HashMap<>();

    private final WorkHistory history = new History();

    /** When each work item first reached production. */
    private final Map<WorkItemId, Instant> inProduction = new HashMap<>();

    private final ProductionRepository production = new ProductionRepository() {
        @Override
        public void record(java.util.Collection<WorkItemId> workItems, String version, Instant deployedAt) {
            workItems.forEach(item -> inProduction.putIfAbsent(item, deployedAt));
        }

        @Override
        public List<Produced> deployed(Instant from, Instant until) {
            return inProduction.entrySet().stream()
                    .filter(entry -> !entry.getValue().isBefore(from) && entry.getValue().isBefore(until))
                    .map(entry -> new Produced(entry.getKey(), entry.getValue()))
                    .toList();
        }
    };

    private final EndedChanges changes = new EndedChanges(
            answering(Projects.class, "accessOf", arguments -> arguments[0].equals("ops")
                    ? ProjectAccess.EVERY
                    : new ProjectAccess(false, Set.of("default", "shop"))),
            history,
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
                            id -> outcomes.getOrDefault(id, merged(false, false))))),
            answering(RunCosts.class, "ofWorkItems", arguments -> ((Collection<?>) arguments[0]).stream()
                    .collect(Collectors.toMap(Function.identity(), _ -> new RunCosts.Cost(BigDecimal.TWO, true)))),
            new MergeSamples() {
                @Override
                public Map<WorkItemId, MergeReview> of(Collection<WorkItemId> workItemIds) {
                    return reviews;
                }

                @Override
                public List<Pending> waitingFor(String user) {
                    throw new UnsupportedOperationException();
                }
            });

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

    // ---- outcomes of given work items, for other contexts

    @Test
    void aWorkItemIsAcceptedExactlyIfTheFigureOfDeliveryCountsItSo() {
        work("shop", 1);
        returned.add(work("other", 1));
        outcomes.put(work("shop", 1), merged(true, false));
        outcomes.put(work("shop", 1), merged(false, true));
        outcomes.put(work("shop", 1), merged(false, null));
        // One reason is enough, also if something else is not known.
        outcomes.put(work("shop", 1), merged(true, null));
        var closed = work("shop", 1);
        cancelled.add(closed);
        outcomes.put(closed, new PullRequestOutcome(PullRequestOutcome.Ending.CLOSED, false, null, "url"));
        var none = new PullRequestOutcome(PullRequestOutcome.Ending.NONE, false, null, null);
        outcomes.put(work("shop", 1), none);
        var withdrawn = work("shop", 1);
        cancelled.add(withdrawn);
        outcomes.put(withdrawn, none);

        var ids = rows.stream().map(row -> row.work().id()).toList();
        var results = results(ids);

        var listed = listed("ops", DeliveryFigure.ACCEPTANCE).stream()
                .collect(Collectors.toMap(one -> one.change().work().id(), Contribution::accepted));
        assertEquals(
                List.of(
                        Judgement.ACCEPTED, Judgement.CHANGED, Judgement.CHANGED, Judgement.CHANGED, Judgement.UNKNOWN,
                        Judgement.CHANGED, Judgement.CHANGED, Judgement.NOT_DECIDED, Judgement.NOT_DECIDED),
                ids.stream().map(id -> results.get(id).judgement()).toList());
        results.forEach((id, result) -> assertEquals(
                switch (result.judgement()) {
                    case ACCEPTED -> true;
                    case CHANGED -> false;
                    case UNKNOWN, NOT_REVIEWED, NOT_DECIDED -> null;
                },
                listed.get(id)));
        assertEquals(1, figures("ops").acceptance().unknown());
        assertEquals(State.CLOSED, results.get(closed).state());
        assertEquals(State.CANCELLED, results.get(withdrawn).state());
        assertEquals(State.DONE, results.get(ids.getFirst()).state());
    }

    @Test
    void whatTheFactoryMergedIsAcceptedByItsReviewAloneAndTheListHasTheSameWork() {
        var byTheFactory = new PullRequestOutcome(PullRequestOutcome.Ending.MERGED, false, false, "url", true);
        var waiting = work("shop", 1);
        var notDrawn = work("shop", 1);
        var unrecorded = work("shop", 1);
        var passed = work("shop", 1);
        var defect = work("shop", 1);
        var returnedBefore = work("shop", 1);
        for (var id : List.of(waiting, notDrawn, unrecorded, passed, defect, returnedBefore)) {
            outcomes.put(id, byTheFactory);
        }
        reviews.put(waiting, MergeReview.WAITING);
        reviews.put(notDrawn, MergeReview.NOT_DRAWN);
        reviews.put(passed, MergeReview.PASSED);
        reviews.put(defect, MergeReview.DEFECT);
        reviews.put(returnedBefore, MergeReview.PASSED);
        returned.add(returnedBefore);

        var acceptance = figures("ops").acceptance();
        var listed = listed("ops", DeliveryFigure.ACCEPTANCE).stream()
                .collect(Collectors.toMap(one -> one.change().work().id(), Function.identity()));

        assertEquals(3, acceptance.count());
        assertEquals(1, acceptance.accepted());
        assertEquals(3, acceptance.notReviewed());
        assertEquals(0, acceptance.unknown());
        assertEquals(Set.of(passed, defect, returnedBefore), listed.keySet());
        assertEquals(List.of(DeliveryFigures.Reason.SAMPLE_DEFECT), listed.get(defect).reasons());
        assertEquals(List.of(DeliveryFigures.Reason.GATE), listed.get(returnedBefore).reasons());
        assertEquals(6, figures("ops").leadTime().count());
        assertEquals(6, figures("ops").cost().count());
        assertEquals(Judgement.NOT_REVIEWED, results(List.of(unrecorded)).get(unrecorded).judgement());
    }

    @Test
    void openWorkAndReviewsAreAnsweredToo() {
        var open = new WorkItemId(UUID.randomUUID());
        rounds.put(open, 2);
        var review = change("shop", 1);
        rows.add(new Row(review, UNTIL, true));

        var results = results(List.of(open, review.id()));

        assertEquals(new WorkResult(open, State.OPEN, null, Judgement.NOT_DECIDED, 2), results.get(open));
        assertEquals(new WorkResult(review.id(), State.DONE, UNTIL, Judgement.NOT_DECIDED, 0), results.get(review.id()));
        assertEquals(Map.of(), results(List.of()));
    }

    @Test
    void theOutcomesOfAHundredWorkItemsAreOneLookupInEachContext() {
        for (int i = 0; i < 100; i++) {
            work("shop", i % 14);
        }

        assertEquals(100, results(rows.stream().map(row -> row.work().id()).toList()).size());

        assertEquals(List.of("ended", "work", "gates", "outcomes", "ofWorkItems", "rounds"), asked);
    }

    // ---- helpers

    private static PullRequestOutcome merged(boolean returnedByReview, Boolean peopleCommitted) {
        return new PullRequestOutcome(PullRequestOutcome.Ending.MERGED, returnedByReview, peopleCommitted, "url");
    }

    private Map<WorkItemId, WorkResult> results(List<WorkItemId> ids) {
        return new FindWorkOutcomesQueryHandler(changes, history)
                .handle(new FindWorkOutcomesQuery(ids))
                .getResponse()
                .stream()
                .collect(Collectors.toMap(WorkResult::workItemId, Function.identity()));
    }

    @Test
    void workCountsForTheTimeToProductionFromItsIntentToItsFirstDeployment() {
        var merged = work("shop", 3);
        var deployed = work("shop", 2);
        production.record(List.of(deployed), "1.0", UNTIL.minus(Duration.ofDays(1)));
        production.record(List.of(deployed), "1.0", UNTIL);

        var figures = figures("ops");

        assertEquals(2, figures.leadTime().count());
        assertEquals(1, figures.timeToProduction().count());
        assertEquals(
                List.of(deployed),
                listed("ops", DeliveryFigure.TIME_TO_PRODUCTION).stream()
                        .map(one -> one.change().work().id())
                        .toList());
        assertTrue(listed("ops", DeliveryFigure.TIME_TO_PRODUCTION).getFirst().change().leadTime()
                .compareTo(Duration.ZERO) > 0);
        assertFalse(listed("ops", DeliveryFigure.TIME_TO_PRODUCTION).stream()
                .anyMatch(one -> one.change().work().id().equals(merged)));
    }

    private DeliveryFigures figures(String user, String... projects) {
        return new FindDeliveryFiguresQueryHandler(changes, production)
                .handle(new FindDeliveryFiguresQuery(user, Set.of(projects), WEEK))
                .getResponse();
    }

    private List<Contribution> listed(String user, DeliveryFigure figure, String... projects) {
        return new FindFigureWorkQueryHandler(changes, production)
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
                    .map(row -> new EndedWork(row.work().id(), row.endedAt(), !cancelled.contains(row.work().id())))
                    .toList();
        }

        @Override
        public List<EndedWork> ended(Collection<WorkItemId> workItemIds) {
            asked.add("ended");
            return rows.stream()
                    .filter(row -> workItemIds.contains(row.work().id()))
                    .map(row -> new EndedWork(row.work().id(), row.endedAt(), !cancelled.contains(row.work().id())))
                    .toList();
        }

        @Override
        public Map<WorkItemId, Integer> reworkRounds(Collection<WorkItemId> workItemIds) {
            asked.add("rounds");
            return rounds;
        }

        @Override
        public Map<WorkItemId, Instant> lastBlocked(Collection<WorkItemId> workItemIds) {
            throw new UnsupportedOperationException();
        }
    }

    private class Rows implements WorkFigures {

        @Override
        public java.util.Set<dev.asf.platform.kernel.WorkItemId> following(
                String workflow, java.util.Collection<dev.asf.platform.kernel.WorkItemId> workItemIds) {
            throw new UnsupportedOperationException();
        }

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
