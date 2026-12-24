package dev.asf.workmanagement.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.core.ImpactAnalysis.Impact;
import dev.asf.workmanagement.core.ImpactAnalysis.Kind;
import dev.asf.workmanagement.core.PlanningRefusal.Reason;
import dev.asf.workmanagement.core.application.decidescopechange.DecideScopeChangeCommand;
import dev.asf.workmanagement.core.application.decidescopechange.DecideScopeChangeCommandHandler;
import dev.asf.workmanagement.core.application.submitscopechange.SubmitScopeChangeCommand;
import dev.asf.workmanagement.core.application.submitscopechange.SubmitScopeChangeCommandHandler;
import dev.asf.workmanagement.core.domain.model.AcceptanceCriterion;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementContent;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.model.ScopeChange;
import dev.asf.workmanagement.core.domain.model.Slice;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** An active iteration with requirement 1, split into S1 (AC-1), S2 (AC-2) and S3 (AC-3) after S1. */
class ScopeChangesTest {

    private final FakePlanning shop = new FakePlanning();

    @BeforeEach
    void running() {
        shop.iterating = new ProjectView.Iterations(
                false, 2, new BigDecimal(15), new BigDecimal(800), 180, new BigDecimal(40));
        shop.rules = new CompiledWorkflow.Iterations(false, List.of(), List.of("product-owner"));
        shop.roles.put("paula", Set.of("product-owner"));
        var first = requirement(1, text("AC-1", "one"), text("AC-2", "two"), text("AC-3", "three"));
        first.split(1, 1, List.of(
                        slice("S1", List.of("AC-1")), slice("S2", List.of("AC-2")), slice("S3", List.of("AC-3"), "S1")),
                first.latest().criterionIds(), false, "ann");
        requirement(2, text("AC-1", "one"));
        requirement(3, text("AC-1", "one"));
        var iteration = Iteration.createNew(
                "shop", 14, "", 2, shop.projects().capacity(shop.shop()), "ann");
        iteration.plan(1, "", 2, iteration.capacity(), new LinkedHashMap<>(Map.of(1, 1)), "ann");
        iteration.start("", List.of(), shop.workflow, "ann", shop.clock.instant());
        shop.save(iteration);
        first.commit(1, 14, shop.workflow);
        shop.starter().startDue(shop.shop());
    }

    // ------------------------------------------------------------------------------------------- the analysis

    @Test
    void comparesTheCriteriaAndNamesTheWorkAndTheTestsBehindEach() {
        shop.finish(shop.workOf(1, "S1"), "AC-1");
        write(text("AC-1", "another"), text("AC-2", "two"), text("AC-4", "four"));

        var impact = impact(1, 2, Map.of());

        assertEquals(
                List.of("AC-1 CHANGED one another [Test#AC-1]", "AC-2 UNCHANGED two two []",
                        "AC-4 NEW null four []", "AC-3 REMOVED three null []"),
                impact.criteria().stream()
                        .map(c -> c.id() + " " + c.kind() + " " + c.before() + " " + c.now() + " " + c.tests())
                        .toList());
        // S2 serves only what stays, so nobody has to decide about it. S1 is done, which nothing changes.
        assertEquals(List.of(shop.workOf(1, "S1").id()),
                impact.work().stream().map(ImpactAnalysis.AffectedWork::id).toList());
        assertEquals(List.of("Test#AC-1"), impact.work().getFirst().tests());
        assertEquals(List.of(), impact.undecided());
        // The new work serves the open criteria that nobody works on.
        assertEquals(List.of("AC-1", "AC-4"), impact.added().getFirst().criteria());
        assertEquals(3, impact.before().workItems());
        assertEquals(3, impact.after().workItems(), "S1 has taken its share, S2 runs, S3 never starts");
    }

    @Test
    void asksAboutWorkInEveryStateThatIsNotOver() {
        for (var status : List.of("running", "paused")) {
            if (status.equals("paused")) {
                shop.workOf(1, "S1").pause("ann");
            }
            var impact = impact(1, null, Map.of());
            assertEquals(List.of(shop.workOf(1, "S1").id(), shop.workOf(1, "S2").id()), impact.undecided());
        }
        shop.workOf(1, "S1").cancel("ann");
        assertEquals(List.of(shop.workOf(1, "S2").id()), impact(1, null, Map.of()).undecided());
        shop.workOf(1, "S2").merged();
        // Done, and its coverage is not recorded yet: it is still being finished.
        assertTrue(impact(1, null, Map.of()).work().getFirst().live());
        shop.finish(shop.workOf(1, "S2"), "AC-2");
        assertEquals(List.of(), impact(1, null, Map.of()).undecided());
        assertEquals(List.of("AC-2"), impact(1, null, Map.of()).work().getFirst().criteria());
    }

    @Test
    void whatIsCancelledMustBeDoneAgainAndWhatGoesOnMustNot() {
        write(text("AC-1", "another"), text("AC-2", "two"), text("AC-3", "three"));
        var first = shop.workOf(1, "S1").id();
        assertEquals(List.of("AC-3"), impact(1, 2, Map.of(first, false)).added().getFirst().criteria().stream()
                .filter(id -> !id.equals("AC-1")).toList());
        assertNotEquals(impact(1, 2, Map.of(first, false)).digest(), impact(1, 2, Map.of(first, true)).digest());
        assertEquals(Kind.CHANGED, impact(1, 2, Map.of()).criteria().getFirst().kind());
    }

    // --------------------------------------------------------------------------------------------- the change

    @Test
    void theOldVersionAppliesUntilTheChangeIsApprovedAndThenEverythingChangesAtOnce() {
        write(text("AC-1", "another"), text("AC-2", "two"), text("AC-3", "three"));
        var first = shop.workOf(1, "S1");
        var second = shop.workOf(1, "S2");
        ok(submit(1, 2, Map.of(first.id(), true)));
        assertEquals(1, commitment(1));
        assertEquals(1, shop.requirements.get(1).inForce().version());
        assertNotEquals(WorkItemStatus.CANCELLED, first.status());
        assertEquals(Reason.FORBIDDEN, refusal(decide("ann", true)).reason());

        ok(decide("paula", true));

        assertEquals(2, commitment(1));
        assertEquals(WorkItemStatus.CANCELLED, first.status());
        assertNotEquals(WorkItemStatus.CANCELLED, second.status());
        assertEquals(1, second.requirement().version(), "it keeps the version that it started with");
        var added = shop.workOf(1, "S1");
        assertEquals(2, added.requirement().version());
        assertEquals(List.of("AC-1", "AC-3"), added.requirement().criteria());
        assertEquals(ScopeChange.Status.APPLIED, shop.changes.getFirst().status());
        // Its coverage counts for the criterion that is the same in both.
        shop.finish(second, "AC-2");
        assertTrue(shop.backlogs().of("shop").works(1).covers("AC-2"));
    }

    @Test
    void aRefusedChangeLeavesTheNewVersionInTheBacklog() {
        write(text("AC-1", "another"));
        ok(submit(1, 2, decideAll(1, 2, true)));
        assertEquals(Reason.INVALID, refusal(decide("paula", false, " ")).reason());
        ok(decide("paula", false, "Not now"));
        assertEquals(1, commitment(1));
        assertEquals(2, shop.requirements.get(1).latest().number());
        assertEquals(ScopeChange.Status.REFUSED, shop.changes.getFirst().status());
        assertEquals(Reason.CONFLICT, refusal(decide("paula", true)).reason());
    }

    @Test
    void eachAffectedWorkItemNeedsADecisionAndNoOtherCanBeCancelledThisWay() {
        write(text("AC-1", "another"), text("AC-2", "two"), text("AC-3", "three"));
        var second = shop.workOf(1, "S2").id();
        assertEquals(shop.workOf(1, "S1").id().toString(), refusal(submit(1, 2, Map.of())).subject());
        var foreign = refusal(submit(1, 2, Map.of(shop.workOf(1, "S1").id(), false, second, true)));
        assertEquals(second.toString(), foreign.subject());
        assertTrue(foreign.message().contains("does not affect this work item"));
        assertTrue(shop.changes.isEmpty());
    }

    @Test
    void aChangeThatDoesNotFitCannotBeSubmitted() {
        // Three work items use nine of fifteen hours; four more are too many.
        shop.requirements.get(2).split(1, 1, java.util.stream.IntStream.rangeClosed(1, 4)
                .mapToObj(i -> slice("S" + i, List.of("AC-1"))).toList(), List.of("AC-1"), false, "ann");
        assertEquals(List.of(Scope.Resource.REVIEW_TIME),
                impact(2, 1, Map.of()).excess().stream().map(Scope.Excess::resource).toList());
        assertEquals("REVIEW_TIME", refusal(submit(2, 1, Map.of())).subject());

        ok(submit(3, 1, Map.of()));
        ok(decide("paula", true));
        assertEquals(14, shop.workOf(3, "S1").requirement().iteration());
    }

    @Test
    void aRequirementIsTakenOutAndWhatWaitedNeverStarts() {
        var first = shop.workOf(1, "S1");
        ok(submit(1, null, Map.of(first.id(), false, shop.workOf(1, "S2").id(), true)));
        ok(decide("paula", true));
        assertTrue(shop.iterations.get(14).commitments().isEmpty());
        assertEquals(WorkItemStatus.CANCELLED, shop.workItems.values().stream()
                .filter(work -> work.requirement().slice().equals("S2")).findFirst().orElseThrow().status());
        shop.finish(first, "AC-1");
        assertEquals(0, shop.starter().startDue(shop.shop()));
    }

    @Test
    void workThatEndedBetweenSubmissionAndApprovalNeedsAnotherDecision() {
        write(text("AC-1", "another"), text("AC-2", "two"), text("AC-3", "three"));
        var first = shop.workOf(1, "S1");
        ok(submit(1, 2, Map.of(first.id(), true)));
        shop.finish(first, "AC-1");

        var moved = refusal(decide("paula", true));
        assertEquals(Reason.CONFLICT, moved.reason());
        assertTrue(moved.message().contains("moved on"));
        assertEquals(1, commitment(1));

        // Submitted once more, in place of the one before.
        ok(submit(1, 2, Map.of()));
        assertEquals(List.of(ScopeChange.Status.REPLACED, ScopeChange.Status.SUBMITTED),
                shop.changes("shop", 14).stream().map(ScopeChange::status).toList());
        ok(decide("paula", true));
        assertEquals(2, commitment(1));
        assertEquals(WorkItemStatus.DONE, first.status());
    }

    @Test
    void theEffectThatThePersonReadIsTheOneThatIsSubmitted() {
        write(text("AC-1", "another"));
        var refused = refusal(submit(1, 2, decideAll(1, 2, false), "another digest"));
        assertTrue(refused.message().contains("another one by now"));
    }

    @Test
    void withoutApproversAChangeAppliesAtOnce() {
        shop.rules = null;
        ok(submit(3, 1, Map.of()));
        assertEquals(1, commitment(3));
        assertEquals(ScopeChange.Status.APPLIED, shop.changes.getFirst().status());
    }

    @Test
    void onlyAnActiveIterationIsChangedThisWay() {
        ok(submit(3, 1, Map.of()));
        shop.ends().end(shop.findIteration("shop", 14).orElseThrow(), "ann");
        assertEquals(Reason.CONFLICT, refusal(decide("paula", true)).reason());
        assertEquals(Reason.CONFLICT, refusal(submit(2, 1, Map.of(), "d")).reason());
    }

    @Test
    void whatCannotChangeIsRefused() {
        assertTrue(refusal(submit(1, 1, Map.of(), "d")).message().contains("commits version 1"));
        assertTrue(refusal(submit(2, null, Map.of(), "d")).message().contains("no part of the iteration"));
        assertEquals(Reason.INVALID, refusal(submit(1, 9, Map.of(), "d")).reason());
        // Taken out and put back in the same version, its cancelled work would never start again.
        ok(submit(1, null, decideAll(1, null, true)));
        ok(decide("paula", true));
        assertTrue(refusal(submit(1, 1, Map.of(), "d")).message().contains("was cancelled in this iteration"));
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private int commitment(int requirement) {
        return shop.iterations.get(14).commitment(requirement).orElseThrow().version();
    }

    private Impact impact(int requirement, Integer to, Map<WorkItemId, Boolean> cancels) {
        return shop.scopeChanges().impact(
                shop.findIteration("shop", 14).orElseThrow(), shop.backlogs().of("shop"), requirement, to, cancels);
    }

    private Map<WorkItemId, Boolean> decideAll(int requirement, Integer to, boolean cancel) {
        var decided = new LinkedHashMap<WorkItemId, Boolean>();
        impact(requirement, to, Map.of()).undecided().forEach(id -> decided.put(id, cancel));
        return decided;
    }

    private DomainCommandResponse submit(int requirement, Integer to, Map<WorkItemId, Boolean> cancels) {
        return submit(requirement, to, cancels, impact(requirement, to, cancels).digest());
    }

    private DomainCommandResponse submit(
            int requirement, Integer to, Map<WorkItemId, Boolean> cancels, String digest) {
        return new SubmitScopeChangeCommandHandler(
                        shop, shop, shop.projects(), shop.backlogs(), shop.plans(), shop.scopeChanges(), shop.clock)
                .handle(new SubmitScopeChangeCommand("shop", 14, requirement, to, cancels, digest, "ann"));
    }

    private DomainCommandResponse decide(String person, boolean approved) {
        return decide(person, approved, null);
    }

    /** About the last change that was submitted. */
    private DomainCommandResponse decide(String person, boolean approved, String comment) {
        var change = shop.changes("shop", 14).getLast();
        return new DecideScopeChangeCommandHandler(
                        shop, shop, shop.projects(), shop.backlogs(), shop.plans(), shop.scopeChanges(), shop.clock)
                .handle(new DecideScopeChangeCommand(
                        "shop", 14, change.id(), change.submission().digest(), "product-owner", approved, comment, person));
    }

    private static Object ok(DomainCommandResponse response) {
        assertTrue(response.isSuccess(), String.valueOf(response.getResponse()));
        return response.getResponse();
    }

    private static PlanningRefusal refusal(DomainCommandResponse response) {
        assertTrue(!response.isSuccess(), "it was accepted");
        return (PlanningRefusal) response.getResponse();
    }

    private void write(AcceptanceCriterion... criteria) {
        shop.requirements.get(1).write(1,
                new RequirementContent("Requirement 1", "", "api", List.of(), List.of(criteria)), "ann", Instant.EPOCH);
    }

    private Requirement requirement(int number, AcceptanceCriterion... criteria) {
        return shop.add(Requirement.createNew("shop", number, RequirementLevel.STORY, null, null, "ann",
                new RequirementContent("Requirement " + number, "", "api", List.of(), Arrays.asList(criteria)),
                "ann", Instant.EPOCH));
    }

    private static AcceptanceCriterion text(String id, String text) {
        return new AcceptanceCriterion(id, text);
    }

    private static Slice slice(String id, List<String> criteria, String... dependsOn) {
        return new Slice(id, "Do " + id, "", criteria, List.of(dependsOn));
    }
}
