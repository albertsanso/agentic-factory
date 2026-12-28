package dev.asf.projectworkflow.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.RunCosts.Cost;
import dev.asf.governance.api.RecordedRisks.Recorded;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Exit;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecentComparisonTest {

    private static final WorkItemId ID = new WorkItemId(UUID.randomUUID());
    private static final Stage IMPLEMENT = new Stage("implement", "coder");

    private static Stage test(int rounds, Map<String, RiskTier> gate, List<String> checks) {
        return new Stage(
                "test", "tester", new Rework("implement", rounds),
                gate.isEmpty() ? null : new Gate("implement", gate),
                new Exit(checks, "high", null));
    }

    private static final Stage TEST = test(3, Map.of("code-owner", new RiskTier(1)), List.of("secrets", "tests"));

    private static WorkflowDefinition definition(Stage... stages) {
        return new WorkflowDefinition(new WorkflowRef("simple", "1.0.0"), List.of(stages));
    }

    private static final WorkflowDefinition BASE = definition(IMPLEMENT, TEST);

    private static RecentComparison.Sampled item(int tier, int rounds, Map<String, Cost> costs) {
        return new RecentComparison.Sampled(
                ID, tier < 0 ? null : new Recorded(new RiskTier(tier), List.of()), rounds, costs);
    }

    private static Map<String, Cost> costs(String... roles) {
        var costs = new java.util.HashMap<String, Cost>();
        for (var role : roles) {
            costs.put(role, new Cost(new BigDecimal("2"), true));
        }
        return costs;
    }

    @Test
    void namesAWorkItemOfWhichNobodyWouldBeAskedAnyMore() {
        var draft = definition(IMPLEMENT, test(3, Map.of(), List.of("secrets", "tests")));

        var found = RecentComparison.of(BASE, draft, List.of(item(1, 0, costs("coder", "tester"))));

        assertEquals(1, found.scrutiny().size());
        assertTrue(found.scrutiny().getFirst().less());
        assertEquals(List.of("code-owner"), found.scrutiny().getFirst().before());
        assertEquals(List.of(), found.scrutiny().getFirst().after());
    }

    @Test
    void namesMoreScrutinyAndKeepsWhatThePolicyRecorded() {
        var draft = definition(IMPLEMENT, test(3, Map.of("code-owner", RiskTier.LOWEST), List.of("tests", "code")));

        var found = RecentComparison.of(BASE, draft, List.of(item(0, 0, costs("coder", "tester"))));

        assertTrue(!found.scrutiny().getFirst().less());
        assertEquals(List.of("code"), found.checksAdded());
        assertEquals(List.of("secrets"), found.checksRemoved());
    }

    @Test
    void namesWorkThatWouldHaveBeenBlocked() {
        var draft = definition(IMPLEMENT, test(1, Map.of(), List.of()));

        var found = RecentComparison.of(BASE, draft, List.of(item(1, 2, Map.of())));

        assertEquals(List.of(new RecentComparison.Blocked(ID, 2, 1)), found.blocked());
    }

    @Test
    void estimatesAnAddedAndARemovedStage() {
        var more = definition(IMPLEMENT, TEST, new Stage("review", "reviewer"));
        var sample = List.of(item(1, 0, costs("coder", "tester", "reviewer")));

        var added = RecentComparison.of(BASE, more, sample).estimate();
        assertEquals(new BigDecimal("4.00"), added.baseUsd());
        assertEquals(new BigDecimal("6.00"), added.draftUsd());
        assertTrue(!added.lowerBound());
        var removed = RecentComparison.of(more, BASE, sample).estimate();
        assertEquals(new BigDecimal("4.00"), removed.draftUsd());
    }

    @Test
    void saysThatTheEstimateIsALowerBoundAndNamesTheAgent() {
        var draft = definition(IMPLEMENT, TEST, new Stage("review", "reviewer"));

        var estimate = RecentComparison.of(BASE, draft, List.of(item(1, 0, costs("coder", "tester")))).estimate();

        assertTrue(estimate.lowerBound());
        assertEquals(List.of("reviewer"), estimate.rolesWithoutWork());
        var unpriced = Map.of("coder", new Cost(BigDecimal.ONE, false));
        assertTrue(RecentComparison.of(BASE, BASE, List.of(item(1, 0, unpriced))).estimate().unpriced());
    }

    @Test
    void leavesOutWhoIsAskedOfAWorkItemWithoutAnAssessment() {
        var found = RecentComparison.of(
                BASE, definition(IMPLEMENT), List.of(item(-1, 0, costs("coder", "tester"))));

        assertEquals(1, found.withoutAssessment());
        assertEquals(List.of(), found.scrutiny());
    }

    @Test
    void saysThatThereIsNoWork() {
        var found = RecentComparison.of(BASE, BASE, List.of());

        assertEquals(0, found.sample());
        assertNull(found.estimate());
    }
}
