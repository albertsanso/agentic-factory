package dev.asf.workmanagement.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.ScopeProposal;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.core.application.applyproposal.ApplyProposalCommand;
import dev.asf.workmanagement.core.application.applyproposal.ApplyProposalCommandHandler;
import dev.asf.workmanagement.core.application.requestproposal.RequestProposalCommand;
import dev.asf.workmanagement.core.application.requestproposal.RequestProposalCommandHandler;
import dev.asf.workmanagement.core.domain.model.AcceptanceCriterion;
import dev.asf.workmanagement.core.domain.model.Commitment;
import dev.asf.workmanagement.core.domain.model.Deferral;
import dev.asf.workmanagement.core.domain.model.Deferral.Reason;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import dev.asf.workmanagement.core.domain.model.Judgment;
import dev.asf.workmanagement.core.domain.model.Proposal;
import dev.asf.workmanagement.core.domain.model.ProposalCandidate;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.RequirementContent;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.model.Slice;
import dev.asf.platform.kernel.WorkItemId;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The selection, and what is asked of the agent and done with its answer. Three hours and 40 dollars a work item. */
class ProposalsTest {

    private final FakePlanning shop = new FakePlanning();
    private final List<AgentTask> asked = new ArrayList<>();
    private Optional<ScopeProposal> written = Optional.empty();

    @BeforeEach
    void iterates() {
        shop.iterating = new ProjectView.Iterations(
                false, 2, new BigDecimal(9), new BigDecimal(800), 180, new BigDecimal(40));
        shop.save(Iteration.createNew("shop", 1, "Faster invoices", 2, shop.projects().capacity(shop.shop()), "ann"));
    }

    // ------------------------------------------------------------------------------------------ the selection

    @Test
    void takesWhatServesTheGoalByPriorityAndNumberAsLongAsItFits() {
        requirement(5, 1, List.of());
        requirement(2, 2, List.of());
        requirement(1, 2, List.of());
        requirement(3, 3, List.of());
        requirement(4, null, List.of());

        var selection = select(serving(1, 2, 3, 5));
        assertEquals(List.of(5, 1, 2), numbers(selection));
        assertEquals(List.of(new Deferral(3, Reason.REVIEW_TIME, null, null)), selection.deferrals(),
                "without a priority it is not proposed, and not deferred either");
        assertEquals(selection, select(serving(5, 3, 2, 1)), "the same input in another order");
    }

    @Test
    void givesTheReasonOfEachDeferral() {
        shop.iterating = new ProjectView.Iterations(
                false, 2, new BigDecimal(90), new BigDecimal(80), 180, new BigDecimal(40));
        shop.save(Iteration.createNew("shop", 1, "G", 2, shop.projects().capacity(shop.shop()), "ann"));
        requirement(1, 1, List.of());
        requirement(2, 2, List.of());
        requirement(3, 3, List.of());
        requirement(4, 4, List.of(3));
        requirement(5, 5, List.of(4));
        requirement(6, 6, List.of());
        shop.add(Requirement.createNew("shop", 7, RequirementLevel.STORY, null, 7, "ann",
                new RequirementContent("No criteria", "", "api", List.of(), List.of()), "ann", Instant.EPOCH));
        requirement(8, 8, List.of());

        var judgments = new ArrayList<>(serving(1, 2, 3, 4, 5));
        judgments.add(new Judgment(6, false, "It is about the shop"));
        var selection = select(judgments);

        assertEquals(List.of(1, 2), numbers(selection));
        assertEquals(
                List.of(new Deferral(3, Reason.AGENT_BUDGET, null, null),
                        new Deferral(4, Reason.DEPENDENCY, 3, null),
                        // What it waits for is deferred itself.
                        new Deferral(5, Reason.DEPENDENCY, 4, null),
                        new Deferral(6, Reason.GOAL, null, "It is about the shop"),
                        new Deferral(7, Reason.NOT_READY, null, null),
                        new Deferral(8, Reason.NOT_JUDGED, null, null)),
                selection.deferrals());
    }

    @Test
    void aDependencyMayComeLaterInTheBacklogOrBeFinished() {
        requirement(1, 1, List.of(2));
        requirement(2, 2, List.of());
        requirement(3, 9, List.of());
        requirement(4, 3, List.of(3));
        shop.requirements.get(3).start(1, "ann");
        shop.starter().startDue(shop.shop());
        shop.finish(shop.workOf(3, "S1"), "AC-1");

        assertEquals(List.of(2, 1, 4), numbers(select(serving(1, 2, 4))));
    }

    @Test
    void theChoicesOfPeopleStayAlsoIfTheyExceedTheCapacity() {
        for (int number = 1; number <= 6; number++) {
            requirement(number, number, List.of());
        }
        plan(3, 4, 5, 6);
        var selection = select(serving(1, 2));
        assertEquals(List.of(3, 4, 5, 6), numbers(selection));
        assertEquals(List.of(Reason.REVIEW_TIME, Reason.REVIEW_TIME),
                selection.deferrals().stream().map(Deferral::reason).toList());

        // What somebody took out does not come back, whatever the agent thinks of it.
        plan(3);
        assertEquals(List.of(3, 1, 2), numbers(select(serving(1, 2, 4))));
    }

    // ------------------------------------------------------------------------------------------ the agent

    @Test
    void theAgentIsToldTheGoalAndWhatToJudgeInFences() {
        requirement(1, 1, List.of());
        requirement(2, 2, List.of(1));
        requirement(3, null, List.of());
        ok(request());

        var task = asked.getFirst();
        assertEquals("iteration-planner", task.agentRole());
        assertTrue(task.instructions().contains("```\nFaster invoices\n```"));
        assertTrue(task.instructions().contains("Its open criteria, which its work items must serve: AC-1."));
        assertTrue(task.instructions().contains("depends on the requirements 1"));
        assertFalse(task.instructions().contains("Requirement 3"));
        assertEquals(List.of(new ProposalCandidate(1, 1, List.of("AC-1"), List.of("AC-1"), false),
                        new ProposalCandidate(2, 1, List.of("AC-1"), List.of("AC-1"), false)),
                last().candidates());
        assertTrue(refusal(request()).message().contains("plans this iteration already"));
        assertEquals(1, asked.size());
    }

    @Test
    void ofMoreThanFortyTheMostImportantAreJudgedAndTheOthersNamed() {
        IntStream.rangeClosed(1, 43).forEach(number -> requirement(number, number, List.of()));
        ok(request());
        assertEquals(40, last().candidates().size());
        assertEquals(List.of(41, 42, 43), last().leftOut());

        write(IntStream.rangeClosed(1, 40).mapToObj(number -> judged(number, false)).toArray(ScopeProposal.Judged[]::new));
        end(null);
        assertEquals(Reason.NOT_JUDGED, last().deferrals().getLast().reason());
        assertEquals(43, last().deferrals().size());
    }

    @Test
    void isAppliedAroundWhatPeopleChangedMeanwhile() {
        for (int number = 1; number <= 5; number++) {
            requirement(number, number, List.of());
        }
        plan(3);
        ok(request());
        // While the agent works, somebody adds one, takes one out, and splits another.
        plan(3, 5);
        plan(3, 5, 1);
        plan(3, 5);
        split(3, slice("S1"));
        var before = iteration().revision();
        write(judged(1, true, "S1"), judged(2, true, "S1", "S2"), judged(3, true, "S1", "S2", "S3"),
                judged(4, false), judged(5, false));
        end(null);

        // Five hours are left of nine: 2 with its two work items does not fit beside 3 and 5.
        assertEquals(List.of(3, 5), iteration().commitments().stream().map(Commitment::requirement).toList());
        assertEquals("ann", iteration().commitments().getLast().chosenBy());
        assertEquals(List.of(1), List.copyOf(iteration().removed().keySet()));
        assertEquals("ann", shop.requirements.get(3).latest().split().author(), "the split of the person stays");
        assertEquals(1, shop.requirements.get(3).latest().split().slices().size());
        assertTrue(shop.requirements.get(2).latest().split().byAgent());
        assertEquals(List.of(new Deferral(2, Reason.REVIEW_TIME, null, null),
                new Deferral(4, Reason.GOAL, null, "About 4")), last().deferrals());
        assertEquals(before + 1, iteration().revision());

        // A repeated event changes nothing.
        end("too late");
        assertEquals(Proposal.Status.APPLIED, last().status());
        assertEquals(before + 1, iteration().revision());
    }

    @Test
    void aNewVersionThatWasWrittenMeanwhileKeepsNoSplitOfTheOldOne() {
        requirement(1, 1, List.of());
        ok(request());
        shop.requirements.get(1).write(1, new RequirementContent("Other", "", "api", List.of(),
                List.of(new AcceptanceCriterion("AC-1", "x"), new AcceptanceCriterion("AC-2", "y"))), "bob", Instant.EPOCH);
        write(judged(1, true, "S1"));
        end(null);
        assertNull(shop.requirements.get(1).latest().split());
        assertEquals(2, iteration().commitments().getFirst().version());
    }

    @Test
    void aFailedRunLeavesThePlanAsItWasAndCanBeAskedAgain() {
        requirement(1, 1, List.of());
        requirement(2, 2, List.of());
        plan(2);
        ok(request());
        var before = iteration().state();
        end("The agent gave up");
        assertEquals(Proposal.Status.FAILED, last().status());
        assertEquals("The agent gave up", last().reason());
        assertEquals(before, iteration().state());

        ok(request());
        end(null);
        assertEquals("The agent left no proposal", last().reason());
        ok(request());
        assertEquals(3, asked.size());
    }

    @Test
    void theEndOfAProposalForSomethingElseIsLeftAlone() {
        requirement(1, 1, List.of());
        ok(request());
        var before = iteration().state();

        // Such as the run that drafts the notes of a release.
        ok(new ApplyProposalCommandHandler(shop, shop, shop.backlogs(), proposals())
                .handle(new ApplyProposalCommand(new WorkItemId(UUID.randomUUID()), null)));

        assertTrue(last().running());
        assertEquals(before, iteration().state());
    }

    @Test
    void aLateResultDoesNotTouchAScopeThatWasSubmitted() {
        requirement(1, 1, List.of());
        requirement(2, 2, List.of());
        plan(2);
        ok(request());
        var submitted = iteration();
        submitted.submit(submitted.revision(), "digest", List.of("product-owner"), "ann", Instant.EPOCH);
        shop.save(submitted);
        write(judged(1, true, "S1"), judged(2, true, "S1", "S2"));
        end(null);

        assertEquals(Proposal.Status.DISCARDED, last().status());
        assertEquals(IterationStatus.SUBMITTED, iteration().status());
        assertEquals(1, iteration().commitments().size());
        assertNull(shop.requirements.get(2).latest().split());
        assertTrue(refusal(request()).message().contains("not submitted"));
    }

    @Test
    void withoutTheAgentOrAnythingToJudgePeoplePlanByHand() {
        assertTrue(refusal(request()).message().contains("nothing to propose"));
        requirement(1, 1, List.of());
        failing = true;
        assertTrue(refusal(request()).message().contains("no released version"));
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private boolean failing;

    private Proposals proposals() {
        return new Proposals(
                shop,
                shop,
                fake(RunApi.class, "requestProposal", arguments -> {
                    if (failing) {
                        throw new IllegalStateException("There is no released version of the agent role");
                    }
                    asked.add((AgentTask) arguments[1]);
                    return null;
                }),
                fake(StageResults.class, "scopeProposal", _ -> written),
                shop.clock);
    }

    @SuppressWarnings("unchecked")
    private static <T> T fake(Class<T> type, String method, java.util.function.Function<Object[], Object> answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (_, called, arguments) -> {
            assertEquals(method, called.getName());
            return answer.apply(arguments);
        });
    }

    private DomainCommandResponse request() {
        return new RequestProposalCommandHandler(
                        shop, shop, shop.projects(), shop.backlogs(), shop.plans(), proposals())
                .handle(new RequestProposalCommand("shop", 1, "ann"));
    }

    private void end(String failure) {
        ok(new ApplyProposalCommandHandler(shop, shop, shop.backlogs(), proposals())
                .handle(new ApplyProposalCommand(last().id(), failure)));
    }

    private Proposal last() {
        return shop.proposals("shop", 1).getFirst();
    }

    private Iteration iteration() {
        return shop.findIteration("shop", 1).orElseThrow();
    }

    private void plan(Integer... requirements) {
        var plan = iteration();
        var chosen = new LinkedHashMap<Integer, Integer>();
        Arrays.stream(requirements).forEach(number -> chosen.put(number, 1));
        plan.plan(plan.revision(), plan.goal(), 2, plan.capacity(), chosen, "ann");
        shop.save(plan);
    }

    private void write(ScopeProposal.Judged... judged) {
        written = Optional.of(new ScopeProposal("", List.of(judged)));
    }

    private static ScopeProposal.Judged judged(int number, boolean serves, String... items) {
        return new ScopeProposal.Judged(number, serves, "About " + number, Arrays.stream(items)
                .map(id -> new ScopeProposal.WorkItem(id, "Do " + id, "", List.of("AC-1"), List.of())).toList());
    }

    private ScopeSelection.Selection select(List<Judgment> judgments) {
        return ScopeSelection.select(iteration(), shop.backlogs().of("shop"), judgments);
    }

    private static List<Judgment> serving(Integer... numbers) {
        return Arrays.stream(numbers).map(number -> new Judgment(number, true, "Yes")).toList();
    }

    private static List<Integer> numbers(ScopeSelection.Selection selection) {
        return selection.commitments().stream().map(Commitment::requirement).toList();
    }

    private void requirement(int number, Integer priority, List<Integer> dependsOn) {
        shop.add(Requirement.createNew("shop", number, RequirementLevel.STORY, null, priority, "ann",
                new RequirementContent("Requirement " + number, "", "api", dependsOn,
                        List.of(new AcceptanceCriterion("AC-1", "It works"))),
                "ann", Instant.EPOCH));
    }

    private static Slice slice(String id) {
        return new Slice(id, "Do " + id, "", List.of("AC-1"), List.of());
    }

    private void split(int number, Slice... slices) {
        var requirement = shop.requirements.get(number);
        requirement.split(1, requirement.revision(), List.of(slices), List.of("AC-1"), false, "ann");
    }

    private static Object ok(DomainCommandResponse response) {
        assertTrue(response.isSuccess(), String.valueOf(response.getResponse()));
        return response.getResponse();
    }

    private static PlanningRefusal refusal(DomainCommandResponse response) {
        assertFalse(response.isSuccess(), "it was accepted");
        return (PlanningRefusal) response.getResponse();
    }
}
