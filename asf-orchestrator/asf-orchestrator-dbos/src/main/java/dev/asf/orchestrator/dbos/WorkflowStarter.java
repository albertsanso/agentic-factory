package dev.asf.orchestrator.dbos;

import dev.asf.operations.api.IncidentPrepared;
import dev.asf.operations.api.IncidentReported;
import dev.asf.agentexecution.api.TaskMergeConflict;
import dev.asf.agentexecution.api.TaskMergeFailed;
import dev.asf.agentexecution.api.TaskMerged;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.TasksBlocked;
import dev.asf.workmanagement.api.TasksFinished;
import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.agentexecution.api.RunCompleted;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.changedelivery.api.DeliveryFailed;
import dev.asf.changedelivery.api.FeedbackKind;
import dev.asf.changedelivery.api.PullRequestClosed;
import dev.asf.changedelivery.api.PullRequestFeedback;
import dev.asf.changedelivery.api.DiagnosisPosted;
import dev.asf.changedelivery.api.DiagnosisPrepared;
import dev.asf.changedelivery.api.PullRequestImported;
import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.changedelivery.api.PullRequestOpened;
import dev.asf.changedelivery.api.ReviewPosted;
import dev.asf.governance.api.GateDecided;
import dev.asf.quality.api.StageVerified;
import dev.asf.workmanagement.api.IntentReceived;
import dev.asf.workmanagement.api.StageRequested;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.asf.workmanagement.api.WorkItemView;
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

    /** The pull request of a review is imported: its first stage starts, as for an intent. */
    public void on(UUID eventId, PullRequestImported event) {
        start(eventId, id -> delivery.started(id, event.workItemId().toString()));
    }

    /** The failed build of a diagnosis is read: its stage starts, as for an intent. */
    public void on(UUID eventId, DiagnosisPrepared event) {
        start(eventId, id -> delivery.started(id, event.workItemId().toString()));
    }

    /** The comment is posted: the work is done, with a run or, for a flaky build, without one. */
    public void on(UUID eventId, DiagnosisPosted event) {
        start(eventId, id -> delivery.reviewPosted(
                id, event.workItemId().toString(),
                event.runId() == null ? null : event.runId().value().toString()));
    }

    /** The code of an analysis is there: its stage starts, as for an intent. */
    public void on(UUID eventId, IncidentPrepared event) {
        start(eventId, id -> delivery.started(id, event.workItemId().toString()));
    }

    /** The report is on its incident: the work is done. */
    public void on(UUID eventId, IncidentReported event) {
        start(eventId, id -> delivery.reviewPosted(
                id, event.workItemId().toString(), event.runId().value().toString()));
    }

    public void on(UUID eventId, ReviewPosted event) {
        start(eventId, id -> delivery.reviewPosted(
                id, event.workItemId().toString(), event.runId().value().toString()));
    }

    public void on(UUID eventId, RunCompleted event) {
        if (event.task() != null) {
            start(eventId, id -> delivery.taskSucceeded(
                    id,
                    event.workItemId().toString(),
                    event.stage(),
                    event.task(),
                    event.runId().value().toString()));
            return;
        }
        start(eventId, id -> delivery.stageSucceeded(
                id, event.workItemId().toString(), event.stage(), event.runId().value().toString()));
    }

    public void on(UUID eventId, RunFailed event) {
        if (event.task() != null) {
            taskFailed(eventId, event.workItemId(), event.stage(), event.task(), event.runId(), event.reason());
            return;
        }
        start(eventId, id -> delivery.stageFailed(
                id,
                event.workItemId().toString(),
                event.stage(),
                event.reason(),
                event.runId().value().toString()));
    }

    /** Whoever does a task has nothing to return it to: what it found is the reason of the block. */
    public void on(UUID eventId, DefectsFound event) {
        if (event.task() != null) {
            taskFailed(eventId, event.workItemId(), event.stage(), event.task(), event.runId(), event.findings());
            return;
        }
        start(eventId, id -> delivery.defectsFound(
                id,
                event.workItemId().toString(),
                event.stage(),
                event.findings(),
                event.runId().value().toString()));
    }

    private void taskFailed(
            UUID eventId, WorkItemId workItemId, String stage, String task, RunId runId, String reason) {
        start(eventId, id -> delivery.taskFailed(
                id, workItemId.toString(), stage, task, runId.value().toString(), null, reason));
    }

    public void on(UUID eventId, TaskMerged event) {
        start(eventId, id -> delivery.taskMerged(
                id, event.workItemId().toString(), event.stage(), event.task(), event.mergeId().toString()));
    }

    public void on(UUID eventId, TaskMergeConflict event) {
        start(eventId, id -> delivery.taskConflicted(
                id,
                event.workItemId().toString(),
                event.stage(),
                event.task(),
                event.mergeId().toString(),
                event.files().toArray(String[]::new)));
    }

    public void on(UUID eventId, TaskMergeFailed event) {
        start(eventId, id -> delivery.taskFailed(
                id,
                event.workItemId().toString(),
                event.stage(),
                event.task(),
                null,
                event.mergeId().toString(),
                event.reason()));
    }

    /** All tasks together are what a run is for other stages. */
    public void on(UUID eventId, TasksFinished event) {
        start(eventId, id -> delivery.stageSucceeded(
                id, event.workItemId().toString(), event.stage(), event.runId().value().toString()));
    }

    public void on(UUID eventId, TasksBlocked event) {
        start(eventId, id -> delivery.stageFailed(
                id,
                event.workItemId().toString(),
                event.stage(),
                event.reason(),
                event.runId().value().toString()));
    }

    public void on(UUID eventId, StageVerified event) {
        start(eventId, id -> delivery.stageVerified(
                id,
                event.workItemId().toString(),
                event.stage(),
                event.runId().value().toString(),
                event.verdict().name(),
                event.text()));
    }

    public void on(UUID eventId, StageRequested event) {
        start(eventId, id -> delivery.stageRequested(
                id, event.workItemId().toString(), event.stage(), event.runId().value().toString()));
    }

    public void on(UUID eventId, GateDecided event) {
        start(eventId, id -> delivery.gateDecided(
                id,
                event.workItemId().toString(),
                event.stage(),
                event.runId().value().toString(),
                event.approved(),
                event.comment()));
    }

    public void on(UUID eventId, WorkItemCancelled event) {
        start(eventId, id -> delivery.cancelled(id, event.workItemId().toString()));
    }

    public void on(UUID eventId, PullRequestOpened event) {
        start(eventId, id -> delivery.delivered(
                id, event.workItemId().toString(), event.runId().value().toString(), event.number() != null));
    }

    public void on(UUID eventId, PullRequestFeedback event) {
        // The strongest kind names the feedback: a review is the word of a person, checks are data.
        var kind = event.kinds().contains(FeedbackKind.REVIEW)
                ? WorkItemView.Clarification.Kind.REVIEW
                : event.kinds().contains(FeedbackKind.CHECKS)
                        ? WorkItemView.Clarification.Kind.CHECKS
                        : WorkItemView.Clarification.Kind.CONFLICT;
        start(eventId, id -> delivery.feedbackReceived(
                id,
                event.workItemId().toString(),
                event.runId().value().toString(),
                kind.name(),
                event.text(),
                event.countsAsRound()));
    }

    public void on(UUID eventId, PullRequestMerged event) {
        start(eventId, id -> delivery.pullRequestMerged(id, event.workItemId().toString()));
    }

    public void on(UUID eventId, PullRequestClosed event) {
        start(eventId, id -> delivery.pullRequestClosed(id, event.workItemId().toString()));
    }

    public void on(UUID eventId, DeliveryFailed event) {
        start(eventId, id -> delivery.deliveryFailed(
                id, event.workItemId().toString(), event.runId().value().toString(), event.reason()));
    }

    private void start(UUID eventId, Consumer<String> workflow) {
        var id = eventId.toString();
        dbos.startWorkflow(() -> workflow.accept(id), new StartWorkflowOptions().withWorkflowId(id));
    }
}
