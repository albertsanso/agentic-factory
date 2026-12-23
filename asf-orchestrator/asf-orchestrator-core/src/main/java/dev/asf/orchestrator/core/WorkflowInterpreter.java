package dev.asf.orchestrator.core;

import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Trigger;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import java.util.List;

/** Pure function from definition and trigger to next action; knows nothing about the workflow engine. */
public final class WorkflowInterpreter {

    private final CompiledWorkflow workflow;

    public WorkflowInterpreter(CompiledWorkflow workflow) {
        this.workflow = workflow;
    }

    public Action next(Trigger trigger) {
        return switch (trigger) {
            case Trigger.Started _ -> new Action.StartStage(workflow.stages().getFirst());
            case Trigger.StageRequested(var stage) -> new Action.StartStage(workflow.stages().get(indexOf(stage)));
            case Trigger.StageSucceeded(var stage, var tier) -> succeeded(stage, tier);
            case Trigger.GateDecided(var stage, var approved) -> approved ? after(stage) : returned(stage);
            case Trigger.StageFailed(var stage, var reason) ->
                new Action.Block("Stage '%s' failed: %s".formatted(stage, reason));
            case Trigger.DefectsFound(var stage, var findings, var roundsUsed) ->
                afterDefects(stage, findings, roundsUsed);
            case Trigger.StageVerified(var stage, var verdict, var tier, var text, var roundsUsed) ->
                switch (verdict) {
                    case PASSED -> gateOrAfter(stage, tier);
                    case FAILED -> afterUnmetCriteria(stage, text, roundsUsed);
                    case BROKEN -> new Action.Block("Stage '%s' could not be verified: %s".formatted(stage, text));
                };
            case Trigger.FeedbackReceived(var countsAsRound, var roundsUsed, var text) ->
                afterFeedback(countsAsRound, roundsUsed, text);
        };
    }

    private Action afterDefects(String stageId, String findings, int roundsUsed) {
        // Findings are the result of a review: it goes on as after a success.
        if (workflow.result() == CompiledWorkflow.Result.REVIEW) {
            return after(stageId);
        }
        return rework(stageId, findings, roundsUsed, "found defects", "still found defects");
    }

    /** Unmet exit criteria count like defects, and share the rounds with them. */
    private Action afterUnmetCriteria(String stageId, String text, int roundsUsed) {
        return rework(stageId, text, roundsUsed, "did not meet its exit criteria",
                "still did not meet its exit criteria");
    }

    private Action rework(String stageId, String text, int roundsUsed, String what, String stillWhat) {
        var rework = workflow.stages().get(indexOf(stageId)).rework();
        if (rework == null) {
            return new Action.Block("Stage '%s' %s:\n\n%s".formatted(stageId, what, text));
        }
        if (roundsUsed >= rework.maxRounds()) {
            return new Action.Block("Stage '%s' %s after %d rework rounds:\n\n%s"
                    .formatted(stageId, stillWhat, rework.maxRounds(), text));
        }
        return new Action.Rework(workflow.stages().get(indexOf(rework.stage())));
    }

    /**
     * Feedback returns to the stage that the definition names, with all stages and gates after it. Failed checks count as a round, and
     * block when the rounds are used up; the limit is the highest in the definition, or 0 without any rework.
     */
    private Action afterFeedback(boolean countsAsRound, int roundsUsed, String text) {
        var limit = workflow.stages().stream()
                .map(CompiledWorkflow.Stage::rework)
                .filter(rework -> rework != null)
                .mapToInt(CompiledWorkflow.Rework::maxRounds)
                .max()
                .orElse(0);
        if (countsAsRound && roundsUsed >= limit) {
            return new Action.Block(text);
        }
        return new Action.Revise(workflow.feedbackStage(), countsAsRound);
    }

    /** Exit criteria come before the gate: nobody is asked about a change that does not meet them. */
    private Action succeeded(String stageId, RiskTier tier) {
        var stage = workflow.stages().get(indexOf(stageId));
        return stage.exit() == null ? gateOrAfter(stageId, tier) : new Action.VerifyStage(stage);
    }

    private Action gateOrAfter(String stageId, RiskTier tier) {
        var stage = workflow.stages().get(indexOf(stageId));
        var roles = stage.gate() == null ? List.<String>of() : stage.gate().rolesAt(tier);
        return roles.isEmpty() ? after(stageId) : new Action.OpenGate(stage, roles);
    }

    private Action returned(String stageId) {
        var gate = workflow.stages().get(indexOf(stageId)).gate();
        if (gate == null) {
            throw new IllegalArgumentException("Stage '%s' has no gate".formatted(stageId));
        }
        return new Action.ReturnForChanges(workflow.stages().get(indexOf(gate.returnTo())));
    }

    private Action after(String stageId) {
        var stages = workflow.stages();
        var next = indexOf(stageId) + 1;
        if (next < stages.size()) {
            return new Action.StartStage(stages.get(next));
        }
        return workflow.result() == CompiledWorkflow.Result.REVIEW ? new Action.PostReview() : new Action.Complete();
    }

    private int indexOf(String stageId) {
        var stages = workflow.stages();
        for (int i = 0; i < stages.size(); i++) {
            if (stages.get(i).id().equals(stageId)) {
                return i;
            }
        }
        throw new IllegalArgumentException(
                "Workflow %s@%s has no stage '%s'".formatted(workflow.name(), workflow.version(), stageId));
    }
}
