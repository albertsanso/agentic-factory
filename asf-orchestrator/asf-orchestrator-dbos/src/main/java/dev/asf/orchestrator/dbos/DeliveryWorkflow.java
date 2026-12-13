package dev.asf.orchestrator.dbos;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.orchestrator.core.application.chooseaction.ChooseActionQuery;
import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Trigger;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.dbos.transact.DBOS;
import dev.dbos.transact.workflow.StepOptions;
import dev.dbos.transact.workflow.Workflow;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/**
 * Moves a work item forward by one transition. The workflow ends as soon as it has to wait, for example
 * for an agent run; the event that ends the wait starts the next one. No workflow is kept in memory while
 * waiting, and a new release never has to finish long-running workflows of an older one.
 */
public class DeliveryWorkflow {

    private final DBOS dbos;
    private final QueryBus queries;
    private final WorkItemApi workItems;
    private final RunApi runs;

    public DeliveryWorkflow(DBOS dbos, QueryBus queries, WorkItemApi workItems, RunApi runs) {
        this.dbos = dbos;
        this.queries = queries;
        this.workItems = workItems;
        this.runs = runs;
    }

    /** {@code eventId} also identifies the run this transition starts, so a repeated step cannot start two. */
    @Workflow(name = "started")
    public void started(String eventId, String workItemId) {
        perform(new Trigger.Started(), eventId, workItemId);
    }

    @Workflow(name = "stageSucceeded")
    public void stageSucceeded(String eventId, String workItemId, String stage) {
        perform(new Trigger.StageSucceeded(stage), eventId, workItemId);
    }

    @Workflow(name = "stageFailed")
    public void stageFailed(String eventId, String workItemId, String stage, String reason) {
        perform(new Trigger.StageFailed(stage, reason), eventId, workItemId);
    }

    private void perform(Trigger trigger, String eventId, String workItemId) {
        DomainQueryResponse<Action> response = queries.push(new ChooseActionQuery(trigger));
        var id = WorkItemId.parse(workItemId);
        switch (response.getResponse()) {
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
