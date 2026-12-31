package dev.asf.orchestrator.core;

import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Trigger;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import java.util.List;
import java.util.TreeSet;

/** Pure function from definition and trigger to next action; knows nothing about the workflow engine. */
public final class WorkflowInterpreter {

    /** The approver of a gate about a specification, and of no other: the person who asked for the work. */
    private static final String REQUESTER = "requester";

    private final CompiledWorkflow workflow;

    public WorkflowInterpreter(CompiledWorkflow workflow) {
        this.workflow = workflow;
    }

    public Action next(Trigger trigger) {
        return switch (trigger) {
            case Trigger.Started(var fromBrief) -> new Action.StartStage(workflow.stages()
                    .get(fromBrief && workflow.specifies() && workflow.stages().size() > 1 ? 1 : 0));
            case Trigger.StageRequested(var stage) -> new Action.StartStage(workflow.stages().get(indexOf(stage)));
            case Trigger.StageSucceeded(var stage, var tier, var policyRoles) -> succeeded(stage, tier, policyRoles);
            case Trigger.GateDecided(var stage, var approved) -> approved ? after(stage) : returned(stage);
            case Trigger.StageFailed(var stage, var reason) ->
                new Action.Block("Stage '%s' failed: %s".formatted(stage, reason));
            case Trigger.DefectsFound(var stage, var findings, var roundsUsed) ->
                afterDefects(stage, findings, roundsUsed);
            case Trigger.StageVerified(
                    var stage, var verdict, var tier, var policyRoles, var text, var roundsUsed) ->
                switch (verdict) {
                    case PASSED -> gateOrAfter(stage, tier, policyRoles);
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
                    .formatted(stageId, stillWhat, rework.maxRounds(), text), roles(rework.stage(), stageId));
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
            // The checks saw the work of every stage from the one that the feedback returns to.
            return new Action.Block(
                    text, roles(workflow.feedbackStage().id(), workflow.stages().getLast().id()));
        }
        return new Action.Revise(workflow.feedbackStage(), countsAsRound);
    }

    /** The agent roles of the stages {@code from} up to {@code to}, each once: nothing tells which of them is at fault. */
    private List<String> roles(String from, String to) {
        return workflow.stages().subList(indexOf(from), indexOf(to) + 1).stream()
                .map(CompiledWorkflow.Stage::agentRole)
                .distinct()
                .toList();
    }

    /** Exit criteria come before the gate: nobody is asked about a change that does not meet them. */
    private Action succeeded(String stageId, RiskTier tier, List<String> policyRoles) {
        var stage = workflow.stages().get(indexOf(stageId));
        return stage.exit() == null ? gateOrAfter(stageId, tier, policyRoles) : new Action.VerifyStage(stage);
    }

    /**
     * The policy adds its roles to those of the gate, or opens one that the definition does not have. Only after the
     * last stage: a later one can still change what was approved.
     */
    private Action gateOrAfter(String stageId, RiskTier tier, List<String> policyRoles) {
        var stage = workflow.stages().get(indexOf(stageId));
        var roles = new TreeSet<>(stage.gate() == null ? List.of() : stage.gate().rolesAt(tier));
        if (deliversChange(stage)) {
            roles.addAll(policyRoles);
        }
        return roles.isEmpty() ? after(stageId) : new Action.OpenGate(stage, List.copyOf(roles));
    }

    /** Whether what follows the stage is the delivery of a change, and not of a review or a specification. */
    private boolean deliversChange(CompiledWorkflow.Stage stage) {
        return workflow.result() == CompiledWorkflow.Result.CHANGE
                && stage.equals(workflow.stages().getLast())
                && (stage.gate() == null || !stage.gate().approvers().containsKey(REQUESTER));
    }

    private Action returned(String stageId) {
        var gate = workflow.stages().get(indexOf(stageId)).gate();
        // Without one, the policy asked for the gate: the work returns to where feedback on the change goes.
        if (gate == null) {
            return new Action.ReturnForChanges(workflow.feedbackStage());
        }
        return new Action.ReturnForChanges(workflow.stages().get(indexOf(gate.returnTo())));
    }

    private Action after(String stageId) {
        var stages = workflow.stages();
        var next = indexOf(stageId) + 1;
        if (next < stages.size()) {
            return new Action.StartStage(stages.get(next));
        }
        // A review and a diagnosis are posted: nothing is delivered.
        return workflow.result() == CompiledWorkflow.Result.CHANGE ? new Action.Complete() : new Action.PostReview();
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
