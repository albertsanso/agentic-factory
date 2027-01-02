package dev.asf.orchestrator.core;

import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Trigger;
import dev.asf.orchestrator.core.domain.model.Trigger.Verdict;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Exit;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.Severity;
import java.util.Set;
import dev.asf.projectworkflow.api.CompiledWorkflow.Gate;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkflowInterpreterTest {

    private static final RiskTier TIER = new RiskTier(2);

    private static final Stage IMPLEMENT = new Stage("implement", "coder");
    private static final Stage TEST = new Stage("test", "tester", new Rework("implement", 3));

    private final WorkflowInterpreter interpreter =
            new WorkflowInterpreter(new CompiledWorkflow("simple", "1.0.0", List.of(IMPLEMENT, TEST)));

    @Test
    void startsWithTheFirstStage() {
        assertEquals(new Action.StartStage(IMPLEMENT), interpreter.next(new Trigger.Started()));
    }

    @Test
    void workFromABriefStartsAfterTheSpecificationStageIfThereIsOne() {
        var specify = new Stage(
                "specify",
                "analyst",
                null,
                new CompiledWorkflow.Gate("specify", Map.of("requester", new RiskTier(0))),
                null);
        var plan = new Stage("plan", "planner");
        var specifying = new WorkflowInterpreter(new CompiledWorkflow("simple", "2.0.0", List.of(specify, IMPLEMENT)));
        var planned = new WorkflowInterpreter(
                new CompiledWorkflow("planned", "1.0.0", List.of(specify, plan, IMPLEMENT)));

        assertEquals(new Action.StartStage(IMPLEMENT), specifying.next(new Trigger.Started(true)));
        assertEquals(new Action.StartStage(specify), specifying.next(new Trigger.Started(false)));
        assertEquals(new Action.StartStage(plan), planned.next(new Trigger.Started(true)));
        // Without a specification stage, as simple@1.2.0, the first stage starts.
        assertEquals(new Action.StartStage(IMPLEMENT), interpreter.next(new Trigger.Started(true)));
    }

    @Test
    void startsARequestedStageWithItsAgentRole() {
        assertEquals(new Action.StartStage(TEST), interpreter.next(new Trigger.StageRequested("test")));
    }

    @Test
    void movesToTheNextStage() {
        assertEquals(new Action.StartStage(TEST), interpreter.next(succeeded("implement", TIER)));
    }

    @Test
    void completesAfterTheLastStage() {
        assertEquals(new Action.Complete(), interpreter.next(succeeded("test", TIER)));
    }

    @Test
    void blocksWhenAStageFails() {
        assertEquals(
                new Action.Block("Stage 'test' failed: red build"),
                interpreter.next(new Trigger.StageFailed("test", "red build")));
    }

    @Test
    void returnsToTheEarlierStageWhileRoundsAreLeft() {
        for (int used = 0; used < 3; used++) {
            assertEquals(
                    new Action.Rework(IMPLEMENT),
                    interpreter.next(new Trigger.DefectsFound("test", "off by one", used)));
        }
    }

    @Test
    void blocksWithTheFindingsWhenTheRoundsAreUsedUp() {
        assertEquals(
                new Action.Block("Stage 'test' still found defects after 3 rework rounds:\n\noff by one", List.of("coder", "tester")),
                interpreter.next(new Trigger.DefectsFound("test", "off by one", 3)));
    }

    @Test
    void blocksWithTheFindingsInAStageThatHasNothingToReturnTo() {
        assertEquals(
                new Action.Block("Stage 'implement' found defects:\n\nno tests"),
                interpreter.next(new Trigger.DefectsFound("implement", "no tests", 0)));
    }

    @Test
    void feedbackReturnsToTheFirstStage() {
        assertEquals(
                new Action.Revise(IMPLEMENT, true), interpreter.next(new Trigger.FeedbackReceived(true, 0, "red")));
        assertEquals(
                new Action.Revise(IMPLEMENT, false), interpreter.next(new Trigger.FeedbackReceived(false, 0, "review")));
    }

    @Test
    void feedbackReturnsToTheStageThatTheDefinitionNames() {
        var specified = new WorkflowInterpreter(new CompiledWorkflow(
                "simple",
                "2.0.0",
                List.of(new Stage("specify", "analyst"), IMPLEMENT, TEST),
                CompiledWorkflow.Result.CHANGE,
                "implement"));

        assertEquals(
                new Action.Revise(IMPLEMENT, true), specified.next(new Trigger.FeedbackReceived(true, 0, "red")));
        assertEquals(
                new Action.Revise(IMPLEMENT, false), specified.next(new Trigger.FeedbackReceived(false, 9, "review")));
        assertEquals(new Action.Block("red", List.of("coder", "tester")), specified.next(new Trigger.FeedbackReceived(true, 3, "red")));
    }

    @Test
    void failedChecksBlockOnceTheRoundsAreUsedUp() {
        assertEquals(
                new Action.Revise(IMPLEMENT, true), interpreter.next(new Trigger.FeedbackReceived(true, 2, "red")));
        assertEquals(new Action.Block("red", List.of("coder", "tester")), interpreter.next(new Trigger.FeedbackReceived(true, 3, "red")));
    }

    @Test
    void failedChecksBlockAtOnceWithoutAnyReworkInTheDefinition() {
        var plain = new WorkflowInterpreter(
                new CompiledWorkflow("plain", "1.0.0", List.of(IMPLEMENT, new Stage("test", "tester"))));

        assertEquals(new Action.Block("red", List.of("coder", "tester")), plain.next(new Trigger.FeedbackReceived(true, 0, "red")));
        assertEquals(
                new Action.Revise(IMPLEMENT, false), plain.next(new Trigger.FeedbackReceived(false, 0, "review")));
    }

    @Test
    void aReviewAndAConflictNeverBlock() {
        assertEquals(
                new Action.Revise(IMPLEMENT, false),
                interpreter.next(new Trigger.FeedbackReceived(false, 99, "rename it")));
    }

    @Test
    void theLimitIsTheHighestInTheDefinition() {
        var two = new CompiledWorkflow(
                "two",
                "1.0.0",
                List.of(IMPLEMENT, new Stage("a", "x", new Rework("implement", 2)), new Stage("b", "y", new Rework("implement", 5))));

        assertEquals(
                new Action.Revise(IMPLEMENT, true),
                new WorkflowInterpreter(two).next(new Trigger.FeedbackReceived(true, 4, "red")));
        assertEquals(new Action.Block("red", List.of("coder", "x", "y")), new WorkflowInterpreter(two).next(new Trigger.FeedbackReceived(true, 5, "red")));
    }

    @Test
    void usedUpRoundsNameTheRolesFromTheStageReturnedToUpToTheOneThatSentTheWorkBack() {
        var stages = List.of(
                new Stage("specify", "analyst"),
                IMPLEMENT,
                TEST,
                new Stage("fix", "coder"),
                new Stage("review", "reviewer", new Rework("implement", 3)),
                new Stage("security", "security"));
        var full = new WorkflowInterpreter(new CompiledWorkflow(
                "long", "1.0.0", stages, CompiledWorkflow.Result.CHANGE, "implement"));

        assertEquals(
                List.of("coder", "tester", "reviewer"),
                roundsUsedBy(full, new Trigger.DefectsFound("review", "a bug", 3)));
        assertEquals(
                List.of("coder", "tester", "reviewer"),
                roundsUsedBy(full, new Trigger.StageVerified(
                        "review", Verdict.FAILED, TIER, List.of(), "a secret", 3)));
        assertEquals(
                List.of("coder", "tester", "reviewer", "security"),
                roundsUsedBy(full, new Trigger.FeedbackReceived(true, 3, "red")));

        // Questions, a failed run and a check that could not run are no used-up rounds, however many were used.
        assertEquals(List.of(), roundsUsedBy(full, new Trigger.DefectsFound("specify", "Which one?", 3)));
        assertEquals(List.of(), roundsUsedBy(full, new Trigger.StageFailed("review", "no model")));
        assertEquals(
                List.of(),
                roundsUsedBy(full, new Trigger.StageVerified(
                        "review", Verdict.BROKEN, TIER, List.of(), "no scanner", 3)));
    }

    private static List<String> roundsUsedBy(WorkflowInterpreter workflow, Trigger trigger) {
        return assertInstanceOf(Action.Block.class, workflow.next(trigger)).roundsUsedBy();
    }

    @Test
    void rejectsAnUnknownStage() {
        assertThrows(
                IllegalArgumentException.class, () -> interpreter.next(succeeded("deploy", TIER)));
    }

    private static final Stage GATED_IMPLEMENT = new Stage(
            "implement",
            "coder",
            null,
            new Gate(
                    "implement",
                    Map.of("code-owner", new RiskTier(2), "security", new RiskTier(3))));
    private static final Stage GATED_TEST = new Stage(
            "test",
            "tester",
            new Rework("implement", 3),
            new Gate("implement", Map.of("code-owner", new RiskTier(2))));

    private final WorkflowInterpreter gated =
            new WorkflowInterpreter(new CompiledWorkflow("simple", "1.1.0", List.of(GATED_IMPLEMENT, GATED_TEST)));

    @Test
    void opensAGateForTheRolesThatTheTierRequires() {
        assertEquals(
                new Action.OpenGate(GATED_IMPLEMENT, List.of("code-owner")),
                gated.next(succeeded("implement", new RiskTier(2))));
        assertEquals(
                new Action.OpenGate(GATED_IMPLEMENT, List.of("code-owner", "security")),
                gated.next(succeeded("implement", new RiskTier(3))));
    }

    @Test
    void opensNoGateBelowTheLowestTier() {
        assertEquals(
                new Action.StartStage(GATED_TEST),
                gated.next(succeeded("implement", new RiskTier(1))));
        assertEquals(new Action.Complete(), gated.next(succeeded("test", new RiskTier(1))));
    }

    @Test
    void opensNoGateForDefects() {
        assertEquals(
                new Action.Rework(GATED_IMPLEMENT), gated.next(new Trigger.DefectsFound("test", "off by one", 0)));
    }

    @Test
    void completesAfterAnApprovedGateOnTheLastStage() {
        assertEquals(
                new Action.StartStage(GATED_TEST), gated.next(new Trigger.GateDecided("implement", true)));
        assertEquals(new Action.Complete(), gated.next(new Trigger.GateDecided("test", true)));
    }

    @Test
    void returnsToTheStageThatTheGateNames() {
        assertEquals(
                new Action.ReturnForChanges(GATED_IMPLEMENT), gated.next(new Trigger.GateDecided("test", false)));
    }

    private static final Stage CHECKED = new Stage(
            "test", "tester", new Rework("implement", 3),
            new Gate("implement", Map.of("code-owner", new RiskTier(2))),
            new Exit(Set.of(QualityCheck.SECRETS), Severity.HIGH, null));

    private final WorkflowInterpreter checking =
            new WorkflowInterpreter(new CompiledWorkflow("simple", "1.2.0", List.of(IMPLEMENT, CHECKED)));

    @Test
    void checksTheCriteriaBeforeTheGate() {
        assertEquals(new Action.VerifyStage(CHECKED), checking.next(succeeded("test", TIER)));
    }

    @Test
    void opensTheGateOnceTheCriteriaAreMet() {
        assertEquals(new Action.OpenGate(CHECKED, List.of("code-owner")), checking.next(verified(Verdict.PASSED, TIER, 0)));
        assertEquals(new Action.Complete(), checking.next(verified(Verdict.PASSED, new RiskTier(1), 0)));
    }

    @Test
    void unmetCriteriaReworkOrBlockLikeDefects() {
        assertEquals(new Action.Rework(IMPLEMENT), checking.next(verified(Verdict.FAILED, TIER, 2)));
        assertEquals(
                new Action.Block(
                        "Stage 'test' still did not meet its exit criteria after 3 rework rounds:\n\na secret",
                        List.of("coder", "tester")),
                checking.next(verified(Verdict.FAILED, TIER, 3)));
    }

    @Test
    void blocksWhenTheCriteriaCannotBeChecked() {
        assertEquals(
                new Action.Block("Stage 'test' could not be verified: a secret"),
                checking.next(verified(Verdict.BROKEN, TIER, 0)));
    }

    private static Trigger verified(Verdict verdict, RiskTier tier, int roundsUsed) {
        return new Trigger.StageVerified("test", verdict, tier, List.of(), "a secret", roundsUsed);
    }

    private static final Stage REVIEW = new Stage("review", "pull-request-reviewer");
    private static final Stage SECURITY = new Stage("security", "pull-request-security");

    private final WorkflowInterpreter reviewing = new WorkflowInterpreter(new CompiledWorkflow(
            "review", "1.0.0", List.of(REVIEW, SECURITY), CompiledWorkflow.Result.REVIEW));

    @Test
    void findingsOfAReviewLeadOnAsASuccessDoes() {
        assertEquals(new Action.StartStage(SECURITY), reviewing.next(new Trigger.DefectsFound("review", "a bug", 0)));
        assertEquals(new Action.PostReview(), reviewing.next(new Trigger.DefectsFound("security", "a hole", 99)));
        assertEquals(new Action.StartStage(SECURITY), reviewing.next(succeeded("review", TIER)));
        assertEquals(new Action.PostReview(), reviewing.next(succeeded("security", TIER)));
    }

    @Test
    void aFailedRunOfAReviewStillBlocks() {
        assertEquals(
                new Action.Block("Stage 'review' failed: no model"),
                reviewing.next(new Trigger.StageFailed("review", "no model")));
    }

    @Test
    void anIncidentReportIsPostedAfterItsStageAndBlocksAfterAFailure() {
        var analysing = new WorkflowInterpreter(new CompiledWorkflow(
                "incident", "1.0.0", List.of(new Stage("analyse", "sre")), CompiledWorkflow.Result.INCIDENT));

        assertEquals(new Action.PostReview(), analysing.next(succeeded("analyse", TIER)));
        assertEquals(
                new Action.Block("Stage 'analyse' failed: no model"),
                analysing.next(new Trigger.StageFailed("analyse", "no model")));
    }

    @Test
    void aDiagnosisIsPostedAfterItsStageAndBlocksAfterAFailure() {
        var diagnosing = new WorkflowInterpreter(new CompiledWorkflow(
                "diagnosis", "1.0.0", List.of(new Stage("diagnose", "build-analyst")),
                CompiledWorkflow.Result.DIAGNOSIS));

        assertEquals(new Action.PostReview(), diagnosing.next(succeeded("diagnose", TIER)));
        assertEquals(new Action.PostReview(), diagnosing.next(succeeded("diagnose", TIER, "code-owner")));
        assertEquals(
                new Action.Block("Stage 'diagnose' failed: no model"),
                diagnosing.next(new Trigger.StageFailed("diagnose", "no model")));
    }

    private static Trigger succeeded(String stage, RiskTier tier, String... policyRoles) {
        return new Trigger.StageSucceeded(stage, tier, List.of(policyRoles));
    }

    @Test
    void thePolicyOpensAGateAfterTheLastStageThatHasNone() {
        assertEquals(new Action.StartStage(TEST), interpreter.next(succeeded("implement", TIER, "code-owner")));
        assertEquals(
                new Action.OpenGate(TEST, List.of("code-owner")),
                interpreter.next(succeeded("test", TIER, "code-owner")));
        assertEquals(new Action.Complete(), interpreter.next(new Trigger.GateDecided("test", true)));
    }

    @Test
    void thePolicyAddsItsRolesToAGateThatAsksForLessAndTakesNoneFromOneThatAsksForMore() {
        assertEquals(
                new Action.OpenGate(GATED_TEST, List.of("code-owner", "security")),
                gated.next(succeeded("test", TIER, "security")));
        assertEquals(
                new Action.OpenGate(GATED_TEST, List.of("legal")),
                gated.next(succeeded("test", new RiskTier(1), "legal")));
        assertEquals(
                new Action.OpenGate(GATED_TEST, List.of("code-owner")), gated.next(succeeded("test", TIER)));
    }

    @Test
    void aGateBeforeTheLastStageAsksOnlyItsOwnRolesAndThePolicyAsksAgainAfterTheLast() {
        var early = new WorkflowInterpreter(
                new CompiledWorkflow("early", "1.0.0", List.of(GATED_IMPLEMENT, TEST)));

        assertEquals(
                new Action.OpenGate(GATED_IMPLEMENT, List.of("code-owner")),
                early.next(succeeded("implement", TIER, "code-owner", "legal")));
        assertEquals(new Action.StartStage(TEST), early.next(new Trigger.GateDecided("implement", true)));
        assertEquals(
                new Action.OpenGate(TEST, List.of("code-owner", "legal")),
                early.next(succeeded("test", TIER, "code-owner", "legal")));
    }

    @Test
    void thePolicyAddsItsRolesOnceTheCriteriaAreMetAndNotBefore() {
        assertEquals(
                new Action.VerifyStage(CHECKED), checking.next(succeeded("test", TIER, "code-owner", "security")));
        assertEquals(
                new Action.OpenGate(CHECKED, List.of("code-owner", "security")),
                checking.next(new Trigger.StageVerified(
                        "test", Verdict.PASSED, TIER, List.of("code-owner", "security"), "", 0)));
        assertEquals(
                new Action.Rework(IMPLEMENT),
                checking.next(new Trigger.StageVerified(
                        "test", Verdict.FAILED, TIER, List.of("code-owner"), "a secret", 0)));
    }

    @Test
    void thePolicyAsksNobodyAboutAReviewOrASpecification() {
        assertEquals(
                new Action.PostReview(),
                reviewing.next(succeeded("security", RiskTier.HIGHEST, "code-owner", "security")));
        var specify = new Stage(
                "specify", "analyst", null, new Gate("specify", Map.of("requester", RiskTier.LOWEST)));
        var specifying = new WorkflowInterpreter(new CompiledWorkflow("idea", "1.0.0", List.of(specify)));
        assertEquals(
                new Action.OpenGate(specify, List.of("requester")),
                specifying.next(succeeded("specify", RiskTier.HIGHEST, "code-owner", "security")));
    }

    /** The last stage of {@code standard@1.0.0}, which people approve one tier earlier than that of {@code simple}. */
    @Test
    void theStandardWorkflowAsksACodeOwnerFromTierOneAndSecurityFromTierTwoOn() {
        var security = new Stage(
                "security", "security", new Rework("implement", 3),
                new Gate("implement", Map.of("code-owner", new RiskTier(1), "security", new RiskTier(2))));
        var standard =
                new WorkflowInterpreter(new CompiledWorkflow("standard", "1.0.0", List.of(IMPLEMENT, TEST, security)));

        assertEquals(new Action.Complete(), standard.next(succeeded("security", RiskTier.LOWEST)));
        assertEquals(
                new Action.OpenGate(security, List.of("code-owner")),
                standard.next(succeeded("security", new RiskTier(1))));
        assertEquals(
                new Action.OpenGate(security, List.of("code-owner", "security")),
                standard.next(succeeded("security", TIER)));
    }

    /** {@code WorkflowFilesTest} shows that the stages of the shipped files are the same. */
    @Test
    void theStandardWorkflowWithIterationsDecidesAsTheOneBefore() {
        var security = new Stage(
                "security", "security", new Rework("implement", 3),
                new Gate("implement", Map.of("code-owner", new RiskTier(1), "security", new RiskTier(2))));
        var stages = List.of(IMPLEMENT, TEST, security);
        var before = new WorkflowInterpreter(new CompiledWorkflow("standard", "1.0.0", stages));
        var after = new WorkflowInterpreter(new CompiledWorkflow(
                "standard", "1.1.0", stages, CompiledWorkflow.Result.CHANGE, null,
                new CompiledWorkflow.Iterations(false, List.of("product-owner"), List.of("product-owner"))));

        for (int level = 0; level <= RiskTier.HIGHEST.level(); level++) {
            for (var stage : stages) {
                var outcome = succeeded(stage.id(), new RiskTier(level));
                assertEquals(before.next(outcome), after.next(outcome));
            }
        }
    }

    @Test
    void changesRequestedAtAGateOfThePolicyReturnToTheStageOfFeedback() {
        assertEquals(
                new Action.ReturnForChanges(IMPLEMENT), interpreter.next(new Trigger.GateDecided("test", false)));
        var named = new WorkflowInterpreter(new CompiledWorkflow(
                "simple",
                "3.0.0",
                List.of(new Stage("design", "architect"), IMPLEMENT, TEST),
                CompiledWorkflow.Result.CHANGE,
                "implement"));
        assertEquals(new Action.ReturnForChanges(IMPLEMENT), named.next(new Trigger.GateDecided("test", false)));
    }
}
