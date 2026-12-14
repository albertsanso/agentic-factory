package dev.asf.orchestrator.core;

import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Trigger;
import dev.asf.projectworkflow.api.CompiledWorkflow;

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
            case Trigger.StageSucceeded(var stage) -> after(stage);
            case Trigger.StageFailed(var stage, var reason) ->
                new Action.Block("Stage '%s' failed: %s".formatted(stage, reason));
            case Trigger.DefectsFound(var stage, var findings, var roundsUsed) ->
                afterDefects(stage, findings, roundsUsed);
        };
    }

    private Action afterDefects(String stageId, String findings, int roundsUsed) {
        var rework = workflow.stages().get(indexOf(stageId)).rework();
        if (rework == null) {
            return new Action.Block("Stage '%s' found defects:\n\n%s".formatted(stageId, findings));
        }
        if (roundsUsed >= rework.maxRounds()) {
            return new Action.Block("Stage '%s' still found defects after %d rework rounds:\n\n%s"
                    .formatted(stageId, rework.maxRounds(), findings));
        }
        return new Action.Rework(workflow.stages().get(indexOf(rework.stage())));
    }

    private Action after(String stageId) {
        var stages = workflow.stages();
        var next = indexOf(stageId) + 1;
        return next < stages.size() ? new Action.StartStage(stages.get(next)) : new Action.Complete();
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
