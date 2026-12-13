package dev.asf.orchestrator.dbos;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.orchestrator.core.Action;
import dev.asf.orchestrator.core.Trigger;
import dev.asf.orchestrator.core.WorkflowInterpreter;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.dbos.transact.DBOS;
import dev.dbos.transact.workflow.StepOptions;
import dev.dbos.transact.workflow.Workflow;
import java.util.UUID;

/**
 * Moves a work item forward by one transition. The workflow ends as soon as it has to wait, for example
 * for an agent run; the event that ends the wait starts the next one. No workflow is kept in memory while
 * waiting, and a new release never has to finish long-running workflows of an older one.
 */
public class DeliveryWorkflow {

    private final DBOS dbos;
    private final WorkflowInterpreter interpreter;
    private final WorkItemApi workItems;
    private final RunApi runs;

    public DeliveryWorkflow(DBOS dbos, WorkflowInterpreter interpreter, WorkItemApi workItems, RunApi runs) {
        this.dbos = dbos;
        this.interpreter = interpreter;
        this.workItems = workItems;
        this.runs = runs;
    }

    /** {@code eventId} also identifies the run this transition starts, so a repeated step cannot start two. */
    @Workflow(name = "started")
    public void started(String eventId, String workItemId) {
        perform(interpreter.next(new Trigger.Started()), eventId, workItemId);
    }

    @Workflow(name = "stageSucceeded")
    public void stageSucceeded(String eventId, String workItemId, String stage) {
        perform(interpreter.next(new Trigger.StageSucceeded(stage)), eventId, workItemId);
    }

    @Workflow(name = "stageFailed")
    public void stageFailed(String eventId, String workItemId, String stage, String reason) {
        perform(interpreter.next(new Trigger.StageFailed(stage, reason)), eventId, workItemId);
    }

    private void perform(Action action, String eventId, String workItemId) {
        var id = WorkItemId.parse(workItemId);
        switch (action) {
            case Action.StartStage(var stage) -> {
                step("enterStage", () -> workItems.enterStage(id, stage.id()));
                step("requestRun", () -> {
                    var workItem = workItems.find(id).orElseThrow();
                    runs.request(
                            new RunId(UUID.fromString(eventId)),
                            new AgentTask(
                                    id, stage.id(), stage.agentRole(), workItem.repository(), workItem.description()));
                });
            }
            case Action.Complete _ -> step("complete", () -> workItems.complete(id));
            case Action.Block(var reason) -> step("block", () -> workItems.block(id, reason));
        }
    }

    private void step(String name, Runnable body) {
        dbos.runStep(body::run, new StepOptions(name).withMaxAttempts(5));
    }
}
