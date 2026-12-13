package dev.asf.orchestrator.dbos;

import dev.asf.agentexecution.api.RunCompleted;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.workmanagement.api.IntentReceived;
import dev.dbos.transact.DBOS;
import dev.dbos.transact.StartWorkflowOptions;
import java.util.UUID;
import java.util.function.Consumer;

/** Turns domain events into workflows. The event ID is the workflow ID, so a redelivery starts nothing. */
public class WorkflowStarter {

    private final DBOS dbos;
    private final DeliveryWorkflow delivery;

    public WorkflowStarter(DBOS dbos, DeliveryWorkflow delivery) {
        this.dbos = dbos;
        this.delivery = delivery;
    }

    public void on(UUID eventId, IntentReceived event) {
        start(eventId, id -> delivery.started(id, event.workItemId().toString()));
    }

    public void on(UUID eventId, RunCompleted event) {
        start(eventId, id -> delivery.stageSucceeded(id, event.workItemId().toString(), event.stage()));
    }

    public void on(UUID eventId, RunFailed event) {
        start(eventId, id -> delivery.stageFailed(id, event.workItemId().toString(), event.stage(), event.reason()));
    }

    private void start(UUID eventId, Consumer<String> workflow) {
        var id = eventId.toString();
        dbos.startWorkflow(() -> workflow.accept(id), new StartWorkflowOptions().withWorkflowId(id));
    }
}
