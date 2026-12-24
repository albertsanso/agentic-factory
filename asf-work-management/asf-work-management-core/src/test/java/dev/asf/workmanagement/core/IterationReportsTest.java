package dev.asf.workmanagement.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.AgentReport;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.api.GateRecord;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.quality.api.FindingRecord;
import dev.asf.quality.api.Verdict;
import dev.asf.quality.api.VerificationRecord;
import dev.asf.workmanagement.core.IterationReport.Cost;
import dev.asf.workmanagement.core.IterationReport.Decision;
import dev.asf.workmanagement.core.domain.model.AcceptanceCriterion;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementContent;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.model.RequirementStatus;
import dev.asf.workmanagement.core.domain.model.Slice;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The figures of a report, and what closing does with what is unfinished. */
class IterationReportsTest {

    private final FakePlanning shop = new FakePlanning();
    private final Map<WorkItemId, RunCosts.Cost> costs = new HashMap<>();
    private final Map<WorkItemId, List<VerificationRecord>> verifications = new HashMap<>();
    private final Map<WorkItemId, List<AgentReport>> agentReports = new HashMap<>();
    private final Map<WorkItemId, GateRecord> gates = new HashMap<>();
    private final Instant start = shop.clock.instant();

    @BeforeEach
    void iterates() {
        shop.iterating = new ProjectView.Iterations(
                false, 2, new BigDecimal(60), new BigDecimal(800), 180, new BigDecimal(40));
    }

    @Test
    void countsWhatIsDeliveredWhatIsOpenAndWhatTestsCover() {
        requirement(1, "AC-1", "AC-2");
        requirement(2, "AC-1", "AC-2");
        requirement(3, "AC-1");
        run(1, 2, 3);
        shop.finish(shop.workOf(1, "S1"), "AC-1", "AC-2");
        shop.finish(shop.workOf(2, "S1"), "AC-1");

        var report = report();
        assertEquals(List.of(1), report.delivered().stream().map(IterationReport.Delivered::requirement).toList());
        assertEquals(List.of(2, 3), report.open().stream().map(IterationReport.Open::requirement).toList());
        assertEquals(List.of("AC-2"), report.open().getFirst().criteria());
        assertTrue(report.open().getFirst().live().isEmpty());
        assertEquals(shop.workOf(3, "S1").id(), report.open().getLast().live().getFirst().id());
        assertEquals(5, report.criteria());
        assertEquals(3, report.covered());
        amounts(120, report.estimated());
        assertEquals(0, new BigDecimal(9).compareTo(report.review().estimatedHours()));
    }

    /** The dashboard says how far an iteration is by the same rule, and without its costs and findings. */
    @Test
    void theProgressOfAnActiveIterationCountsWhatItsReportCallsDelivered() {
        requirement(1, "AC-1");
        requirement(2, "AC-1", "AC-2");
        requirement(3, "AC-1");
        var number = run(1, 2, 3);
        shop.finish(shop.workOf(1, "S1"), "AC-1");
        // Its work is done, but no test covers one of its criteria.
        shop.finish(shop.workOf(2, "S1"), "AC-1");
        var active = new ActiveIterations(shop, shop.backlogs());

        var progress = active.of(Optional.empty());

        assertEquals(1, progress.size());
        assertEquals(number, progress.getFirst().number());
        assertEquals(3, progress.getFirst().committed());
        assertEquals(1, progress.getFirst().finished());
        assertEquals(report().delivered().size(), progress.getFirst().finished());
        assertEquals(shop.running("shop").orElseThrow().endsAt(), progress.getFirst().endsAt());
        assertEquals(progress, active.of(Optional.of(java.util.Set.of("shop"))));
        assertEquals(List.of(), active.of(Optional.of(java.util.Set.of("other"))));

        end(number);
        assertEquals(List.of(), active.of(Optional.empty()), "In review, its page asks for decisions");
    }

    @Test
    void addsUpTheCostAndSaysWhenItIsALowerBound() {
        requirement(1, "AC-1");
        requirement(2, "AC-1");
        requirement(3, "AC-1");
        run(1, 2, 3);
        cost(shop.workOf(1, "S1"), "3.50", true);
        cost(shop.workOf(2, "S1"), "2", true);
        amounts(5.5, report().actual());
        assertTrue(report().actual().complete(), "one that has not run yet cost nothing");

        cost(shop.workOf(3, "S1"), "1", false);
        amounts(6.5, report().actual());
        assertFalse(report().actual().complete(), "a model had no price");
    }

    @Test
    void doesNotCountAgainWhatACarriedOverWorkItemCostBefore() {
        requirement(1, "AC-1");
        var first = run(1);
        cost(shop.workOf(1, "S1"), "10", true);
        end(first);
        close(first, Map.of(1, Decision.CARRY_OVER));
        amounts(10, shop.reports.get(first).actual());

        var second = run(1);
        cost(shop.workOf(1, "S1"), "14.25", true);
        var report = report(second);
        amounts(4.25, report.actual());
        assertTrue(report.work().getFirst().carriedOver());
        amounts(10, shop.reports.get(first).actual());
    }

    @Test
    void namesTheFindingsThatNobodyAcceptedAndThoseOfTheLastReports() {
        requirement(1, "AC-1");
        requirement(2, "AC-1");
        run(1, 2);
        var checked = shop.workOf(1, "S1").id();
        verifications.put(checked, List.of(new VerificationRecord("test", Verdict.PASSED, List.of(
                new FindingRecord(Severity.MEDIUM, "secrets", "a.txt", 1, "A key", null, null),
                new FindingRecord(Severity.LOW, "secrets", "b.txt", 1, "An example", "bob", "It is none")))));
        agentReports.put(checked, List.of(new AgentReport("review", "reviewer", "", List.of(
                new AgentReport.Finding("low", "style", "", 0, "A long method", "")), List.of(), List.of())));

        // The other one was never verified, which is no finding and no error.
        assertEquals(
                List.of(new IterationReport.Finding(checked, null, "medium", "a.txt", "A key"),
                        new IterationReport.Finding(checked, "reviewer", "low", "", "A long method")),
                report().findings());
    }

    @Test
    void countsTheDecisionsOfPeopleAndHowLongTheyWereWaitedFor() {
        requirement(1, "AC-1");
        run(1);
        gates.put(shop.workOf(1, "S1").id(), new GateRecord(null, List.of(
                gate(start.plusSeconds(60), start.plusSeconds(60 * 31)),
                gate(start.plusSeconds(6000), start.plusSeconds(6000 + 600), start.plusSeconds(6000 + 1200)),
                // From the iteration that started the work.
                gate(start.minusSeconds(9000), start.minusSeconds(8000)))));

        assertEquals(3, report().review().decisions());
        assertEquals(30 + 20, report().review().waitedMinutes());
    }

    @Test
    void addsUpShortWaitsBeforeItRoundsThem() {
        requirement(1, "AC-1");
        run(1);
        gates.put(shop.workOf(1, "S1").id(), new GateRecord(null, List.of(
                gate(start.plusSeconds(60), start.plusSeconds(60 + 50)),
                gate(start.plusSeconds(600), start.plusSeconds(600 + 40)),
                gate(start.plusSeconds(900), start.plusSeconds(900 + 45)))));

        assertEquals(2, report().review().waitedMinutes());
    }

    @Test
    void listsWorkOutsideTheScopeThatArrivedDuringTheIteration() {
        requirement(1, "AC-1");
        intent("Before", start.minusSeconds(1), null);
        var number = run(1);
        var urgent = intent("Hotfix", start.plusSeconds(5), "The shop is down");
        intent("Tidy up", start.plusSeconds(6), null);
        cost(urgent, "2", true);
        shop.clock = Clock.offset(shop.clock, Duration.ofDays(3));
        end(number);
        intent("After", shop.clock.instant().plusSeconds(1), null);

        var unplanned = report(number).unplanned();
        assertEquals(List.of("Hotfix", "Tidy up"), unplanned.stream().map(IterationReport.Unplanned::title).toList());
        assertEquals("The shop is down", unplanned.getFirst().urgentReason());
        amounts(2, unplanned.getFirst().cost());
        amounts(0, report(number).actual());
    }

    @Test
    void eachUnfinishedRequirementNeedsADecision() {
        requirement(1, "AC-1");
        requirement(2, "AC-1");
        var number = run(1, 2);
        shop.finish(shop.workOf(1, "S1"), "AC-1");
        end(number);

        var refusal = refused(() -> close(number, Map.of()));
        assertEquals("2", refusal.subject());
        assertEquals("1", refused(() -> close(number, Map.of(1, Decision.RETURN, 2, Decision.RETURN))).subject());
        assertEquals(IterationStatus.IN_REVIEW, shop.iterations.get(number).status());
        assertTrue(shop.reports.isEmpty());
    }

    @Test
    void whatIsReturnedIsCancelledAndCanBeCommittedAgain() {
        split(requirement(1, "AC-1", "AC-2"),
                slice("S1", List.of("AC-1")), slice("S2", List.of("AC-2"), "S1"));
        var number = run(1);
        shop.finish(shop.workOf(1, "S1"), "AC-1");
        shop.starter().startDue(shop.shop());
        var second = shop.workOf(1, "S2");
        end(number);
        close(number, Map.of(1, Decision.RETURN));

        assertEquals(WorkItemStatus.CANCELLED, second.status());
        assertEquals(WorkItemStatus.DONE, shop.workOf(1, "S1").status());
        assertEquals(
                List.of(WorkItemStatus.DONE, WorkItemStatus.CANCELLED),
                shop.findReport("shop", number).orElseThrow().work().stream().map(IterationReport.Work::status).toList());
        assertEquals(RequirementStatus.PARTIALLY_DELIVERED, shop.backlogs().of("shop").status(1));
        assertTrue(shop.planned("shop").isEmpty());

        // Only what is left counts and starts again.
        var next = run(1);
        assertEquals(1, Scope.of(shop.iterations.get(next), shop.backlogs().of("shop")).use().workItems());
        assertEquals(next, shop.workOf(1, "S2").requirement().iteration());
        amounts(40, report(next).estimated());
    }

    @Test
    void whatIsCarriedOverComesFirstInTheNextPlanWithWhatIsOpenAndItsWorkGoesOn() {
        split(requirement(1, "AC-1", "AC-2"),
                slice("S1", List.of("AC-1")), slice("S2", List.of("AC-2"), "S1"));
        requirement(2, "AC-1");
        var number = run(1);
        shop.finish(shop.workOf(1, "S1"), "AC-1");
        end(number);
        // Somebody has planned the next one already.
        var planned = Iteration.createNew("shop", 50, "Next", 2, shop.projects().capacity(shop.shop()), "ann");
        planned.plan(1, "Next", 2, planned.capacity(), Map.of(2, 1), "ann");
        shop.save(planned);
        close(number, Map.of(1, Decision.CARRY_OVER));

        var next = shop.iterations.get(50);
        assertEquals(List.of(1, 2), next.commitments().stream().map(one -> one.requirement()).toList());
        assertTrue(next.commitments().getFirst().carriedOver());
        assertEquals("Next", next.goal());
        var scope = Scope.of(next, shop.backlogs().of("shop"));
        assertEquals(List.of("S2"), scope.entries().getFirst().left().stream().map(Slice::id).toList());
        assertEquals(List.of("AC-2"), shop.backlogs().of("shop").works(1).open());
        // What waited in the first iteration starts with the second.
        assertEquals(1, shop.workItems.size());
        start(50);
        assertEquals(50, shop.workOf(1, "S2").requirement().iteration());
    }

    @Test
    void workThatLeavesACriterionOpenIsNotStartedAgainWithoutANewVersion() {
        requirement(1, "AC-1");
        var number = run(1);
        shop.finish(shop.workOf(1, "S1"));
        end(number);
        close(number, Map.of(1, Decision.CARRY_OVER));
        var next = shop.planned("shop").orElseThrow().number();
        assertTrue(refused(() -> start(next)).message().contains("no test covers AC-1: write a new version"));
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private IterationReports reports() {
        return new IterationReports(
                shop,
                shop,
                new RunCosts() {
                    @Override
                    public Optional<RunCost> ofRun(dev.asf.platform.kernel.RunId id) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public Cost ofWorkItem(WorkItemId id) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public Map<WorkItemId, Cost> ofWorkItems(Collection<WorkItemId> ids) {
                        var found = new HashMap<>(costs);
                        found.keySet().retainAll(ids);
                        return found;
                    }
                },
                id -> verifications.getOrDefault(id, List.of()),
                answering(StageResults.class, "agentReports", id -> agentReports.getOrDefault(id, List.of())),
                id -> Optional.ofNullable(gates.get(id)),
                answering(ChangeDeliveryApi.class, "find", _ -> Optional.empty()),
                shop.clock);
    }

    @SuppressWarnings("unchecked")
    private static <T> T answering(Class<T> type, String method, Function<WorkItemId, Object> answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (_, called, arguments) -> {
            assertEquals(method, called.getName());
            return answer.apply((WorkItemId) arguments[0]);
        });
    }

    /** Plans, and starts, without approvers. */
    private int run(Integer... requirements) {
        var plan = shop.planned("shop").orElseGet(() -> Iteration.createNew(
                "shop", shop.nextIteration("shop"), "", 2, shop.projects().capacity(shop.shop()), "ann"));
        var chosen = new LinkedHashMap<Integer, Integer>();
        Arrays.stream(requirements).forEach(number -> chosen.put(number, 1));
        plan.plan(plan.revision(), "", 2, plan.capacity(), chosen, "ann");
        shop.save(plan);
        start(plan.number());
        return plan.number();
    }

    private void start(int number) {
        var iteration = shop.findIteration("shop", number).orElseThrow();
        var backlog = shop.backlogs().of("shop");
        var scope = Scope.of(iteration, backlog);
        shop.plans().checkStart(shop.shop(), scope, backlog);
        iteration.start("", List.of(), shop.workflow, "ann", shop.clock.instant());
        shop.save(iteration);
        scope.entries().forEach(entry -> entry.requirement().commit(entry.version().number(), number, shop.workflow));
        shop.starter().startDue(shop.shop());
    }

    private void end(int number) {
        shop.ends().end(shop.findIteration("shop", number).orElseThrow(), "ann");
    }

    private void close(int number, Map<Integer, Decision> decisions) {
        new IterationClosing(shop, shop, shop.projects(), reports(), shop.clock)
                .close(shop.shop(), shop.findIteration("shop", number).orElseThrow(), shop.backlogs().of("shop"),
                        decisions, "ann");
    }

    private IterationReport report() {
        return report(shop.running("shop").orElseThrow().number());
    }

    private IterationReport report(int number) {
        return reports().of(shop.iterations.get(number), shop.backlogs().of("shop"), Map.of());
    }

    private static PlanningRefusal refused(org.junit.jupiter.api.function.Executable action) {
        return assertThrows(PlanningRefusedException.class, action).refusal();
    }

    private static void amounts(double expected, Cost cost) {
        assertEquals(0, BigDecimal.valueOf(expected).compareTo(cost.usd()), cost.toString());
    }

    private void cost(WorkItem workItem, String usd, boolean complete) {
        costs.put(workItem.id(), new RunCosts.Cost(new BigDecimal(usd), complete));
    }

    private WorkItem intent(String text, Instant at, String reason) {
        var intent = Intent.createNew("api", "bob", "api", text, at, reason);
        var workItem = WorkItem.createNew(intent, "shop", shop.workflow);
        shop.create(intent, workItem);
        return workItem;
    }

    private static GateRecord.DecidedGate gate(Instant openedAt, Instant... decided) {
        return new GateRecord.DecidedGate("test", GateRecord.Subject.CHANGE, new RiskTier(2), openedAt,
                Arrays.stream(decided)
                        .map(at -> new GateRecord.Decision("code-owner", "bob", true, null, "d", at))
                        .toList());
    }

    private Requirement requirement(int number, String... criteria) {
        return shop.add(Requirement.createNew("shop", number, RequirementLevel.STORY, null, null, "ann",
                new RequirementContent("Requirement " + number, "", "api", List.of(),
                        Arrays.stream(criteria).map(id -> new AcceptanceCriterion(id, "It works")).toList()),
                "ann", Instant.EPOCH));
    }

    private static Slice slice(String id, List<String> criteria, String... dependsOn) {
        return new Slice(id, "Do " + id, "", criteria, List.of(dependsOn));
    }

    private static void split(Requirement requirement, Slice... slices) {
        requirement.split(1, 1, List.of(slices), requirement.latest().criterionIds(), false, "ann");
    }
}
