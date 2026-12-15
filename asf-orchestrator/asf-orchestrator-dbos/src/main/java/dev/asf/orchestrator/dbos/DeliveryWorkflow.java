package dev.asf.orchestrator.dbos;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.api.GateApi;
import dev.asf.orchestrator.core.application.chooseaction.ChooseActionQuery;
import dev.asf.orchestrator.core.application.composeinstructions.ComposeInstructionsQuery;
import dev.asf.orchestrator.core.domain.model.Action;
import dev.asf.orchestrator.core.domain.model.Clarification;
import dev.asf.orchestrator.core.domain.model.Trigger;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.dbos.transact.DBOS;
import dev.dbos.transact.workflow.StepOptions;
import dev.dbos.transact.workflow.Workflow;
import java.util.List;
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
    private final Workflows workflows;
    private final GateApi gates;
    private final ChangeDeliveryApi changeDelivery;

    public DeliveryWorkflow(
            DBOS dbos,
            QueryBus queries,
            WorkItemApi workItems,
            RunApi runs,
            Workflows workflows,
            GateApi gates,
            ChangeDeliveryApi changeDelivery) {
        this.dbos = dbos;
        this.queries = queries;
        this.workItems = workItems;
        this.runs = runs;
        this.workflows = workflows;
        this.gates = gates;
        this.changeDelivery = changeDelivery;
    }

    /** {@code eventId} also identifies the run this transition starts, so a repeated step cannot start two. */
    @Workflow(name = "started")
    public void started(String eventId, String workItemId) {
        perform(new Trigger.Started(), runId(eventId), null, workItemId);
    }

    /**
     * The change is assessed after every stage, also one without a gate, so that its tier is known. In a step of
     * its own: a repeated workflow decides with the same tier.
     */
    @Workflow(name = "stageSucceeded")
    public void stageSucceeded(String eventId, String workItemId, String stage, String runId) {
        var id = WorkItemId.parse(workItemId);
        var run = runId(runId);
        RiskTier tier = dbos.runStep(() -> gates.assess(id, run), options("assessRisk"));
        perform(new Trigger.StageSucceeded(stage, tier), runId(eventId), run, workItemId);
    }

    @Workflow(name = "stageFailed")
    public void stageFailed(String eventId, String workItemId, String stage, String reason, String runId) {
        perform(new Trigger.StageFailed(stage, reason), runId(eventId), runId(runId), workItemId);
    }

    /**
     * The count of rounds is read in a step of its own: a repeated workflow then decides with the count from
     * before its own {@code rework}.
     */
    @Workflow(name = "defectsFound")
    public void defectsFound(String eventId, String workItemId, String stage, String findings, String runId) {
        var id = WorkItemId.parse(workItemId);
        int roundsUsed = dbos.runStep(
                () -> workItems.find(id).orElseThrow().reworkRounds(), options("countReworkRounds"));
        perform(new Trigger.DefectsFound(stage, findings, roundsUsed), runId(eventId), runId(runId), workItemId);
    }

    /** The work item already waits for {@code runId}, which the event of the person's action names. */
    @Workflow(name = "stageRequested")
    public void stageRequested(String eventId, String workItemId, String stage, String runId) {
        perform(new Trigger.StageRequested(stage), runId(runId), runId(runId), workItemId);
    }

    /**
     * The gate after {@code stage} is decided. {@code runId} is the run that the work item still waits for;
     * {@code comment} is what a person asked to change, and null for an approval.
     */
    @Workflow(name = "gateDecided")
    public void gateDecided(
            String eventId, String workItemId, String stage, String runId, boolean approved, String comment) {
        perform(new Trigger.GateDecided(stage, approved), runId(eventId), runId(runId), workItemId, comment);
    }

    @Workflow(name = "cancelled")
    public void cancelled(String eventId, String workItemId) {
        var id = WorkItemId.parse(workItemId);
        step("cancelRuns", () -> runs.cancel(id));
        step("withdrawGates", () -> gates.withdraw(id));
        step("withdrawChangeSet", () -> changeDelivery.withdraw(id));
    }

    /**
     * The pull request of the work item is open, or its change was empty. {@code runId} is the run that the work
     * item has waited for since the last stage.
     */
    @Workflow(name = "delivered")
    public void delivered(String eventId, String workItemId, String runId) {
        step("complete", () -> workItems.complete(WorkItemId.parse(workItemId), runId(runId)));
    }

    /** Delivery failed in a way that repeating it cannot fix. */
    @Workflow(name = "deliveryFailed")
    public void deliveryFailed(String eventId, String workItemId, String runId, String reason) {
        step("block", () -> workItems.block(WorkItemId.parse(workItemId), runId(runId), reason));
    }

    /**
     * {@code newRun} is the run that a started stage gets, and {@code run} the one whose outcome led here, or
     * null for the first stage.
     */
    private void perform(Trigger trigger, RunId newRun, RunId run, String workItemId) {
        perform(trigger, newRun, run, workItemId, null);
    }

    private void perform(Trigger trigger, RunId newRun, RunId run, String workItemId, String comment) {
        var id = WorkItemId.parse(workItemId);
        // A step, so that a short database failure is retried and a repeated workflow decides the same.
        CompiledWorkflow workflow = dbos.runStep(
                () -> workflows.find(workItems.find(id).orElseThrow().workflow()).orElseThrow(),
                options("findWorkflow"));
        DomainQueryResponse<Action> response = queries.push(new ChooseActionQuery(workflow, trigger));
        switch (response.getResponse()) {
            case Action.StartStage(var stage) -> {
                boolean mayRequest = dbos.runStep(
                        () -> workItems.enterStage(id, stage.id(), newRun, run), options("enterStage"));
                if (mayRequest) {
                    step("requestRun", () -> requestRun(id, stage, newRun));
                }
            }
            case Action.Rework(var stage) -> {
                boolean mayRequest = dbos.runStep(
                        () -> workItems.rework(id, stage.id(), newRun, run), options("rework"));
                if (mayRequest) {
                    step("requestRun", () -> requestRun(id, stage, newRun));
                }
            }
            case Action.OpenGate(var stage, var roles) -> {
                boolean mayOpen = dbos.runStep(() -> workItems.awaitApproval(id, run), options("awaitApproval"));
                if (mayOpen) {
                    // The event ID, which also names the new run of other transitions.
                    step("openGate", () -> openGate(newRun.value(), id, stage.id(), run, roles));
                }
            }
            case Action.ReturnForChanges(var stage) -> {
                boolean mayRequest = dbos.runStep(
                        () -> workItems.requestChanges(id, stage.id(), newRun, run, comment),
                        options("requestChanges"));
                if (mayRequest) {
                    step("requestRun", () -> requestRun(id, stage, newRun));
                }
            }
            case Action.Complete _ -> {
                // Read in a step: a repeated workflow decides the same, whatever the configuration says by then.
                var repository = workItems.find(id).orElseThrow().repository();
                boolean delivers = dbos.runStep(() -> changeDelivery.delivers(repository), options("findDelivery"));
                if (delivers) {
                    step("awaitDelivery", () -> workItems.awaitDelivery(id, run));
                } else {
                    step("complete", () -> workItems.complete(id, run));
                }
            }
            case Action.Block(var reason) -> step("block", () -> workItems.block(id, run, reason));
        }
    }

    private void requestRun(WorkItemId id, CompiledWorkflow.Stage stage, RunId runId) {
        var workItem = workItems.find(id).orElseThrow();
        DomainQueryResponse<String> instructions = queries.push(new ComposeInstructionsQuery(
                workItem.description(),
                workItem.clarifications().stream()
                        .map(c -> new Clarification(c.question(), c.answer(), c.requestedChange()))
                        .toList()));
        runs.request(
                runId,
                new AgentTask(
                        id, stage.id(), stage.agentRole(), workItem.repository(), instructions.getResponse()));
        // A cancel may have come in between. Read again: whichever of the two comes last sees the other.
        if (workItems.find(id).orElseThrow().status() == WorkItemStatus.CANCELLED) {
            runs.cancel(id);
        }
    }

    private void openGate(UUID gateId, WorkItemId id, String stage, RunId run, List<String> roles) {
        gates.open(gateId, id, stage, run, roles);
        // As for a run: a cancel may have come in between.
        if (workItems.find(id).orElseThrow().status() == WorkItemStatus.CANCELLED) {
            gates.withdraw(id);
        }
    }

    private void step(String name, Runnable body) {
        dbos.runStep(body::run, options(name));
    }

    private static StepOptions options(String name) {
        return new StepOptions(name).withMaxAttempts(5);
    }

    private static RunId runId(String id) {
        return new RunId(UUID.fromString(id));
    }
}
