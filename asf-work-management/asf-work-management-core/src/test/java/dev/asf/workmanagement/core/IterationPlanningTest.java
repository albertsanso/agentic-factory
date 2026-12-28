package dev.asf.workmanagement.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.core.PlanningRefusal.Reason;
import dev.asf.workmanagement.core.application.changeiteration.ChangeIterationCommand;
import dev.asf.workmanagement.core.application.changeiteration.ChangeIterationCommandHandler;
import dev.asf.workmanagement.core.application.decidescope.DecideScopeCommand;
import dev.asf.workmanagement.core.application.decidescope.DecideScopeCommandHandler;
import dev.asf.workmanagement.core.application.endoverdueiterations.EndOverdueIterationsCommand;
import dev.asf.workmanagement.core.application.endoverdueiterations.EndOverdueIterationsCommandHandler;
import dev.asf.workmanagement.core.application.planiteration.PlanIterationCommand;
import dev.asf.workmanagement.core.application.planiteration.PlanIterationCommandHandler;
import dev.asf.workmanagement.core.application.splitrequirement.SplitRequirementCommand;
import dev.asf.workmanagement.core.application.splitrequirement.SplitRequirementCommandHandler;
import dev.asf.workmanagement.core.application.startiteration.StartIterationCommand;
import dev.asf.workmanagement.core.application.startiteration.StartIterationCommandHandler;
import dev.asf.workmanagement.core.application.startrequirement.StartRequirementCommand;
import dev.asf.workmanagement.core.application.startrequirement.StartRequirementCommandHandler;
import dev.asf.workmanagement.core.application.submitscope.SubmitScopeCommand;
import dev.asf.workmanagement.core.application.submitscope.SubmitScopeCommandHandler;
import dev.asf.workmanagement.core.domain.model.AcceptanceCriterion;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementContent;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.model.RequirementStatus;
import dev.asf.workmanagement.core.domain.model.Slice;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** From a plan to its start, as the handlers do it. Three hours of review and 40 dollars for a work item. */
class IterationPlanningTest {

    private final FakePlanning shop = new FakePlanning();

    @BeforeEach
    void iterates() {
        shop.iterating = new ProjectView.Iterations(false, 2, new BigDecimal(9), new BigDecimal(800), 180, new BigDecimal(40));
        shop.rules = new CompiledWorkflow.Iterations(false, List.of("product-owner"), List.of("product-owner"));
        shop.roles.put("paula", Set.of("product-owner"));
        for (int number = 1; number <= 5; number++) {
            requirement(number, List.of(), "AC-1");
        }
    }

    @Test
    void takesItsCapacityFromTheProjectAndTheBudgetOfAWorkItemForItsCost() {
        shop.iterating = new ProjectView.Iterations(false, 3, BigDecimal.TEN, BigDecimal.ONE, 60, null);
        assertEquals(1, plan());
        assertEquals(new BigDecimal(30).stripTrailingZeros(), iteration(1).capacity().costPerWorkItemUsd());
        assertEquals(3, iteration(1).weeks());
        assertEquals("1", refusal(new PlanIterationCommandHandler(shop, shop, shop.projects())
                .handle(new PlanIterationCommand("shop", "Next", "ann"))).subject());
        shop.iterating = null;
        assertTrue(refusal(new PlanIterationCommandHandler(shop, shop, shop.projects())
                .handle(new PlanIterationCommand("shop", "Next", "ann"))).message().contains("continuous flow"));
    }

    @Test
    void tooMuchScopeIsKeptNamedAndNotStarted() {
        plan();
        ok(choose(1, 2, 3));
        assertEquals(List.of(), scope(1).excess());
        // It fits the budget, and not the hours that people have.
        ok(choose(1, 2, 3, 4));
        assertEquals(4, iteration(1).commitments().size());
        var excess = scope(1).excess();
        assertEquals(List.of(Scope.Resource.REVIEW_TIME), excess.stream().map(Scope.Excess::resource).toList());
        assertEquals(0, new BigDecimal(12).compareTo(excess.getFirst().used()));

        var refused = refusal(submit());
        assertEquals("REVIEW_TIME", refused.subject());
        assertTrue(refused.message().contains("needs 12 hours of review and has 9"));
        assertEquals("REVIEW_TIME", refusal(start()).subject());
        assertTrue(shop.workItems.isEmpty());
    }

    @Test
    void oneThatNobodySplitCountsAsOneWorkItemAndASplitOneAsItsSlices() {
        split(1, slice("S1", List.of("AC-1")), slice("S2", List.of("AC-1"), "S1"));
        plan();
        ok(choose(1, 2));
        assertEquals(3, scope(1).use().workItems());
        assertEquals(0, new BigDecimal(120).compareTo(scope(1).use().costUsd()));
    }

    @Test
    void nothingStartsBeforeTheScopeIsApproved() {
        plan();
        ok(choose(1, 2));
        assertTrue(refusal(start()).message().contains("not approved yet: it needs product-owner"));
        assertTrue(refusal(new StartRequirementCommandHandler(
                        shop, shop, shop.projects(), shop.backlogs(), shop.starter(), shop.sandboxes)
                .handle(new StartRequirementCommand("shop", 1, 1, "ann"))).message().contains("starts with one"));
        ok(submit());
        assertTrue(refusal(start()).message().contains("not approved yet"));
        assertTrue(shop.workItems.isEmpty());
        assertEquals(RequirementStatus.PLANNED, backlog().status(1));

        ok(approve("paula"));
        assertEquals(2, ok(start()));
        assertEquals(IterationStatus.ACTIVE, iteration(1).status());
        assertEquals(1, shop.workOf(1, "S1").requirement().iteration());
        assertEquals(RequirementStatus.IN_PROGRESS, backlog().status(1));
    }

    @Test
    void whoHasTheRoleIsAskedWhenTheyDecide() {
        plan();
        ok(choose(1));
        ok(submit());
        assertEquals(Reason.FORBIDDEN, refusal(approve("ann")).reason());
        shop.roles.put("paula", Set.of());
        assertEquals(Reason.FORBIDDEN, refusal(approve("paula")).reason(), "she lost it");
        // The one who submitted it can approve it, with the role.
        shop.roles.put("ann", Set.of("product-owner"));
        ok(approve("ann"));
        // An approval that was given stays, whoever has the role later.
        shop.roles.clear();
        assertEquals(1, ok(start()));
    }

    @Test
    void anotherSplitOfACommittedRequirementMakesTheApprovalVoid() {
        plan();
        ok(choose(1));
        ok(submit());
        ok(approve("paula"));
        var before = digest();
        ok(new SplitRequirementCommandHandler(shop, shop, shop.projects(), shop.backlogs(), shop.plans())
                .handle(new SplitRequirementCommand("shop", 1, 1, 1,
                        List.of(slice("S1", List.of("AC-1")), slice("S2", List.of("AC-1"))), "ann")));
        assertNotEquals(before, digest());
        assertEquals(IterationStatus.PLANNED, iteration(1).status());
        assertTrue(refusal(start()).message().contains("not approved yet"));
        // One that is not committed concerns nobody.
        ok(submit());
        ok(new SplitRequirementCommandHandler(shop, shop, shop.projects(), shop.backlogs(), shop.plans())
                .handle(new SplitRequirementCommand("shop", 2, 1, 1, List.of(slice("S1", List.of("AC-1"))), "ann")));
        assertEquals(IterationStatus.SUBMITTED, iteration(1).status());
    }

    @Test
    void aNewVersionWaitsInTheBacklogAndTheScopeKeepsTheOneThatWasApproved() {
        plan();
        ok(choose(1));
        ok(submit());
        ok(approve("paula"));
        shop.requirements.get(1).write(1, content("Other", List.of(), "AC-1", "AC-2"), "bob", Instant.EPOCH);
        assertEquals(1, ok(start()));
        assertEquals(1, shop.workOf(1, "S1").requirement().version());
    }

    /** As closing one iteration and starting the next before anything else has happened. */
    @Test
    void aVersionThatWaitsIsTakenOnBeforeTheNextIterationReadsIt() {
        plan();
        ok(choose(1));
        ok(submit());
        ok(approve("paula"));
        shop.waiting = new dev.asf.platform.kernel.WorkflowRef("simple", "2.0.1000");

        // The scope was approved for the version from before, so the start sees that it has another one now.
        assertTrue(refusal(start()).message().contains("not approved"));
        assertEquals("2.0.1000", shop.workflow.version());
    }

    @Test
    void whoIsGoneIsNamedAndNothingStarts() {
        plan();
        ok(choose(1, 2));
        shop.requirements.get(2).arrange(1, null, "bob", null, "bob");
        ok(submit());
        ok(approve("paula"));
        shop.submitters.remove("bob");
        var refused = refusal(start());
        assertEquals("bob, who owns the requirement 2, can no longer submit intents to this project", refused.message());
        assertTrue(shop.workItems.isEmpty());
        assertEquals(IterationStatus.SUBMITTED, iteration(1).status());
    }

    @Test
    void aFailureAtTheLastSliceStartsNothingAndARepeatCreatesNothing() {
        plan();
        ok(choose(1, 2, 3));
        ok(submit());
        ok(approve("paula"));
        shop.failAfter = 2;
        assertThrows(IllegalStateException.class, this::start);
        assertTrue(shop.workItems.isEmpty());

        shop.failAfter = -1;
        ok(start());
        ok(start());
        assertEquals(3, shop.workItems.size());
    }

    @Test
    void slicesWaitAcrossRequirementsAndFollowTheVersionThatTheIterationStartedWith() {
        shop.requirements.clear();
        requirement(1, List.of(), "AC-1");
        requirement(2, List.of(1), "AC-1");
        plan();
        ok(choose(1, 2));
        ok(submit());
        ok(approve("paula"));
        assertEquals(1, ok(start()));
        assertEquals(List.of(1), backlog().unfinishedDependencies(shop.requirements.get(2).latest()));

        // The project switches all the same: what the iteration starts later follows the version from its start.
        var pinned = shop.workflow;
        shop.workflow = new WorkflowRef("simple", "2.1.0");
        shop.finish(shop.workOf(1, "S1"), "AC-1");
        assertEquals(1, shop.starter().startDue(shop.shop()));
        assertEquals(pinned, shop.workOf(2, "S1").workflow());
    }

    @Test
    void theNextIterationWaitsUntilTheOneBeforeIsClosedAndDoesNotTakeItsWork() {
        plan();
        ok(choose(1));
        ok(submit());
        ok(approve("paula"));
        ok(start());
        assertEquals(2, plan());
        assertTrue(refusal(choose(1)).message().contains("Requirement 1 is in iteration 1"));
        ok(choose(2));
        ok(submit());
        ok(approve("paula"));
        for (var status : List.of(IterationStatus.ACTIVE, IterationStatus.IN_REVIEW)) {
            assertEquals(status, iteration(1).status());
            var refused = refusal(start());
            assertEquals("Iteration 1 must be closed first", refused.message());
            assertEquals("1", refused.subject());
            endWhenItsTimeIsOver();
        }
    }

    @Test
    void whenItsTimeIsOverNothingMoreStartsAndWhatRunsGoesOn() {
        split(1, slice("S1", List.of("AC-1")), slice("S2", List.of("AC-1"), "S1"));
        plan();
        ok(choose(1));
        ok(submit());
        ok(approve("paula"));
        ok(start());
        assertEquals(0, new EndOverdueIterationsCommandHandler(shop, shop.ends(), shop, shop.clock)
                .handle(new EndOverdueIterationsCommand()).getResponse());

        endWhenItsTimeIsOver();
        assertEquals(IterationStatus.IN_REVIEW, iteration(1).status());
        assertTrue(backlog().works(1).all().getFirst().live());
        shop.finish(shop.workOf(1, "S1"), "AC-1");
        assertEquals(0, shop.starter().startDue(shop.shop()));
        assertEquals(1, shop.workItems.size());
    }

    @Test
    void onlyWhatCanGetWorkIsCommitted() {
        plan();
        shop.add(Requirement.createNew("shop", 9, RequirementLevel.EPIC, null, null, "ann",
                new RequirementContent("Epic", "", null, List.of(), List.of()), "ann", Instant.EPOCH));
        assertTrue(refusal(choose(9)).message().contains("is an epic"));
        assertEquals(Reason.UNKNOWN, refusal(choose(77)).reason());
        assertEquals(Reason.INVALID, refusal(change(Map.of(1, 5))).reason());
        shop.requirements.get(3).commit(1, 7, shop.workflow);
        shop.starter().startDue(shop.shop());
        shop.finish(shop.workOf(3, "S1"), "AC-1");
        shop.requirements.get(3).release();
        assertTrue(refusal(choose(3)).message().contains("is delivered already"));
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private void endWhenItsTimeIsOver() {
        var later = Clock.offset(shop.clock, Duration.ofDays(14));
        new EndOverdueIterationsCommandHandler(shop, shop.ends(), shop, later).handle(new EndOverdueIterationsCommand());
    }

    private int plan() {
        return (Integer) ok(new PlanIterationCommandHandler(shop, shop, shop.projects())
                .handle(new PlanIterationCommand("shop", "Faster invoices", "ann")));
    }

    private int planned() {
        return shop.planned("shop").or(() -> shop.running("shop")).orElseThrow().number();
    }

    private Iteration iteration(int number) {
        return shop.iterations.get(number);
    }

    private DomainCommandResponse choose(Integer... requirements) {
        var chosen = new LinkedHashMap<Integer, Integer>();
        Arrays.stream(requirements).forEach(number -> chosen.put(number, 1));
        return change(chosen);
    }

    private DomainCommandResponse change(Map<Integer, Integer> chosen) {
        var plan = iteration(planned());
        return new ChangeIterationCommandHandler(shop, shop, shop.projects(), shop.backlogs(), shop.plans())
                .handle(new ChangeIterationCommand(
                        "shop", plan.number(), plan.revision(), plan.goal(), plan.weeks(), plan.capacity(), chosen, "ann"));
    }

    private DomainCommandResponse submit() {
        return new SubmitScopeCommandHandler(
                        shop, shop, shop.projects(), shop.backlogs(), shop.plans(), shop.clock)
                .handle(new SubmitScopeCommand("shop", planned(), iteration(planned()).revision(), "ann"));
    }

    private DomainCommandResponse approve(String person) {
        return new DecideScopeCommandHandler(
                        shop, shop, shop.projects(), shop.backlogs(), shop.plans(), shop.clock)
                .handle(new DecideScopeCommand("shop", planned(), digest(), "product-owner", true, null, person));
    }

    private DomainCommandResponse start() {
        return new StartIterationCommandHandler(
                        shop, shop, shop, shop.projects(), shop.backlogs(), shop.plans(), shop.starter(), shop.clock)
                .handle(new StartIterationCommand("shop", planned(), "ann"));
    }

    private Scope scope(int number) {
        return Scope.of(iteration(number), backlog());
    }

    private String digest() {
        return scope(planned()).digest(shop.workflow);
    }

    private Backlog backlog() {
        return shop.backlogs().of("shop");
    }

    private static Object ok(DomainCommandResponse response) {
        assertTrue(response.isSuccess(), String.valueOf(response.getResponse()));
        return response.getResponse();
    }

    private static PlanningRefusal refusal(DomainCommandResponse response) {
        assertTrue(!response.isSuccess(), "it was accepted");
        return (PlanningRefusal) response.getResponse();
    }

    private void requirement(int number, List<Integer> dependsOn, String... criteria) {
        shop.add(Requirement.createNew("shop", number, RequirementLevel.STORY, null, null, "ann",
                content("Requirement " + number, dependsOn, criteria), "ann", Instant.EPOCH));
    }

    private static RequirementContent content(String title, List<Integer> dependsOn, String... criteria) {
        return new RequirementContent(title, "", "api", dependsOn,
                Arrays.stream(criteria).map(id -> new AcceptanceCriterion(id, "It works for " + id)).toList());
    }

    private static Slice slice(String id, List<String> criteria, String... dependsOn) {
        return new Slice(id, "Do " + id, "", criteria, List.of(dependsOn));
    }

    private void split(int number, Slice... slices) {
        var requirement = shop.requirements.get(number);
        requirement.split(1, requirement.revision(), List.of(slices), requirement.latest().criterionIds(), false, "ann");
    }
}
