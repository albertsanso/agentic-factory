package dev.asf.orchestrator.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.orchestrator.core.domain.model.WalkDemands;
import dev.asf.orchestrator.core.domain.model.WalkReport;
import dev.asf.orchestrator.core.domain.model.WalkReport.Kind;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.Severity;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Exit;
import dev.asf.projectworkflow.api.CompiledWorkflow.Gate;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.projectworkflow.api.CompiledWorkflow.Tasks;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;


class WorkflowWalkTest {

    private static final Set<String> KEEPING = Set.of("coder", "tester");
    private static final WalkDemands HIGH = new WalkDemands(
            Map.of("code-owner", new RiskTier(1), "security", new RiskTier(2)), Set.of(QualityCheck.SECRETS), true);

    private static final Stage SPECIFY = new Stage(
            "specify", "analyst", null, new Gate("specify", Map.of("requester", RiskTier.LOWEST)));
    private static final Stage IMPLEMENT = new Stage("implement", "coder");
    private static final Stage TEST = new Stage(
            "test", "tester", new Rework("implement", 3), null,
            new Exit(Set.of(QualityCheck.SECRETS), Severity.HIGH, null));
    private static final Stage REVIEW = new Stage(
            "review", "reviewer", new Rework("implement", 3),
            new Gate("implement", Map.of("code-owner", new RiskTier(2))));

    private static WalkReport walk(WalkDemands demands, Stage... stages) {
        return new WorkflowWalk(new CompiledWorkflow("simple", "1.0.0", List.of(stages)), KEEPING, demands).walk();
    }

    private static List<WalkReport.Violation> violations(Stage... stages) {
        return walk(HIGH, stages).violations();
    }

    @Test
    void findsNothingWhereEveryDemandFollowsTheLastChange() {
        assertEquals(List.of(), violations(SPECIFY, IMPLEMENT, TEST, REVIEW));
    }

    @Test
    void findsACoderAfterTheChecks() {
        var found = violations(SPECIFY, IMPLEMENT, TEST, new Stage("fix", "coder"), REVIEW);

        assertEquals(1, found.size());
        assertEquals(Kind.CHECK, found.getFirst().kind());
        assertEquals("secrets", found.getFirst().missing());
        assertEquals("fix", found.getFirst().changedBy());
        assertEquals(List.of("specify", "implement", "test", "fix", "review"), found.getFirst().way());
    }

    @Test
    void findsAMissingSpecification() {
        assertEquals(Kind.SPECIFICATION, violations(IMPLEMENT, TEST).getFirst().kind());
    }

    @Test
    void keepsTheDemandsAfterTheLastStageEvenWithAnApprovalBeforeAChange() {
        var early = new Stage("implement", "coder", null,
                new Gate("implement", Map.of("code-owner", RiskTier.LOWEST)));

        assertEquals(List.of(), violations(SPECIFY, early, TEST));
    }

    @Test
    void followsAGateThatReturnsToAnEarlierStage() {
        var report = walk(HIGH, SPECIFY, IMPLEMENT, TEST, REVIEW);

        assertEquals(List.of(), report.violations());
        // Returned for changes, the work runs again through everything, so that the checks still come last.
        assertTrue(report.mostRuns() >= 4);
    }

    @Test
    void boundsTheRunsByTheRoundsThatCanBeUsed() {
        // implement, test, then 3 rounds of implement and test, and one more pair after failed checks of the pull
        // request is not possible, as those share the rounds.
        assertEquals(8, walk(WalkDemands.NONE, IMPLEMENT, TEST).mostRuns());
        var once = new Stage("test", "tester", new Rework("implement", 1));
        assertEquals(4, walk(WalkDemands.NONE, IMPLEMENT, once).mostRuns());
        assertEquals(2, walk(WalkDemands.NONE, IMPLEMENT, new Stage("test", "tester")).mostRuns());
    }

    @Test
    void countsAStageWithTasksOnce() {
        var plan = new Stage("plan", "planner");
        var tasks = new Stage("implement", "coder", null, null, null, new Tasks(4));

        var report = new WorkflowWalk(
                        new CompiledWorkflow("planned", "1.0.0", List.of(plan, tasks, new Stage("test", "tester")),
                                CompiledWorkflow.Result.CHANGE, "implement"),
                        KEEPING,
                        WalkDemands.NONE)
                .walk();

        assertEquals(3, report.mostRuns());
    }

    @Test
    void saysWhoIsAskedAtEachTier() {
        var asked = walk(HIGH, SPECIFY, IMPLEMENT, TEST, REVIEW).asked();

        assertEquals(
                List.of(
                        new WalkReport.Asked(RiskTier.LOWEST, "specify", List.of("requester"), List.of()),
                        new WalkReport.Asked(new RiskTier(1), "specify", List.of("requester"), List.of()),
                        new WalkReport.Asked(new RiskTier(1), "review", List.of(), List.of("code-owner")),
                        new WalkReport.Asked(new RiskTier(2), "specify", List.of("requester"), List.of()),
                        new WalkReport.Asked(new RiskTier(2), "review", List.of("code-owner"), List.of("security")),
                        new WalkReport.Asked(new RiskTier(3), "specify", List.of("requester"), List.of()),
                        new WalkReport.Asked(new RiskTier(3), "review", List.of("code-owner"), List.of("security"))),
                asked);
    }

    @Test
    void walksTheLargestDraftInLessThanASecond() {
        var stages = new ArrayList<Stage>();
        stages.add(SPECIFY);
        var checks = QualityCheck.values();
        for (int i = 1; i < 20; i++) {
            stages.add(new Stage(
                    "stage-" + i,
                    i % 2 == 0 ? "coder" : "tester",
                    new Rework(i == 1 ? "specify" : "stage-" + (i - 1), 10),
                    new Gate("stage-" + i, Map.of("code-owner", new RiskTier(i % 4))),
                    new Exit(Set.of(checks[i % checks.length]), Severity.HIGH, null)));
        }

        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> walk(HIGH, stages.toArray(Stage[]::new)));
    }
}
