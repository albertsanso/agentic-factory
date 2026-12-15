package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.ActionNotAllowedException;
import dev.asf.workmanagement.core.domain.event.DeliveryRequestedEvent;
import dev.asf.workmanagement.core.domain.event.IntentReceivedEvent;
import dev.asf.workmanagement.core.domain.event.StageRequestedEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemCancelledEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/** Aggregate root: owns the lifecycle state of one unit of delivery. */
public class WorkItem extends Entity {

    private final WorkItemId id;
    private final UUID intentId;
    private final String repository;
    private final String description;
    private final WorkflowRef workflow;
    private WorkItemStatus status;
    private String stage;
    private String blockedReason;
    private RunId runId;
    private String dueStage;
    private int reworkRounds;
    private final List<Clarification> clarifications;
    private boolean awaitingApproval;
    private boolean delivering;

    private WorkItem(
            WorkItemId id,
            UUID intentId,
            String repository,
            String description,
            WorkItemStatus status,
            String stage,
            String blockedReason,
            RunId runId,
            String dueStage,
            int reworkRounds,
            List<Clarification> clarifications,
            WorkflowRef workflow,
            boolean awaitingApproval,
            boolean delivering) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.intentId = Objects.requireNonNull(intentId, "intentId must not be null");
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.description = Objects.requireNonNull(description, "description must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.stage = stage;
        this.blockedReason = blockedReason;
        this.runId = runId;
        this.dueStage = dueStage;
        this.reworkRounds = reworkRounds;
        this.clarifications = new ArrayList<>(clarifications);
        this.workflow = Objects.requireNonNull(workflow, "workflow must not be null");
        this.awaitingApproval = awaitingApproval;
        this.delivering = delivering;
    }

    /** The work that a new intent asks for. It follows {@code workflow} from start to end. */
    public static WorkItem createNew(Intent intent, WorkflowRef workflow) {
        var workItem = new WorkItem(
                new WorkItemId(UUID.randomUUID()),
                intent.id(),
                intent.repository(),
                intent.text(),
                WorkItemStatus.RECEIVED,
                null,
                null,
                null,
                null,
                0,
                List.of(),
                workflow,
                false,
                false);
        workItem.publishEvent(IntentReceivedEvent.of(workItem.id));
        return workItem;
    }

    /** A work item loaded from storage: no events. */
    public static WorkItem createExisting(
            WorkItemId id,
            UUID intentId,
            String repository,
            String description,
            WorkItemStatus status,
            String stage,
            String blockedReason,
            RunId runId,
            String dueStage,
            int reworkRounds,
            List<Clarification> clarifications,
            WorkflowRef workflow,
            boolean awaitingApproval,
            boolean delivering) {
        return new WorkItem(
                id,
                intentId,
                repository,
                description,
                status,
                stage,
                blockedReason,
                runId,
                dueStage,
                reworkRounds,
                clarifications,
                workflow,
                awaitingApproval,
                delivering);
    }

    /**
     * The orchestrator starts {@code next} with the run {@code run}, because of the outcome of the run
     * {@code after}, which is null for the first stage. Returns whether that run may be requested: not if the
     * work item waits for another one, is cancelled, or is paused, which keeps the stage for later.
     */
    public boolean enterStage(String next, RunId run, RunId after) {
        if (status == WorkItemStatus.CANCELLED) {
            return false;
        }
        if (run.equals(runId)) {
            return dueStage == null;
        }
        if (!awaits(after)) {
            return false;
        }
        requireOpen();
        runId = run;
        blockedReason = null;
        awaitingApproval = false;
        if (status == WorkItemStatus.PAUSED) {
            dueStage = next;
            return false;
        }
        status = WorkItemStatus.IN_PROGRESS;
        stage = next;
        return true;
    }

    /**
     * As {@link #enterStage}, for the return to {@code next} because the run {@code after} found defects. The
     * round counts when the work item takes on the new run, so once however often this is repeated.
     */
    public boolean rework(String next, RunId run, RunId after) {
        var awaited = runId;
        var mayRequest = enterStage(next, run, after);
        if (!Objects.equals(awaited, runId)) {
            reworkRounds++;
        }
        return mayRequest;
    }

    /**
     * The stage that succeeded with the run {@code run} waits for people. Returns whether its gate may open: not
     * if the work item waits for another run, has ended or is blocked. A paused one stays paused and remembers it.
     */
    public boolean awaitApproval(RunId run) {
        if (status == WorkItemStatus.CANCELLED
                || status == WorkItemStatus.DONE
                || status == WorkItemStatus.BLOCKED
                || !awaits(run)) {
            return false;
        }
        awaitingApproval = true;
        if (status != WorkItemStatus.PAUSED) {
            status = WorkItemStatus.AWAITING_APPROVAL;
        }
        return true;
    }

    /**
     * As {@link #enterStage}, for the return to {@code next} because a person asked for changes to what the run
     * {@code after} produced. When the work item takes on the new run, it keeps the comment and allows the full
     * number of rework rounds again, so once however often this is repeated.
     */
    public boolean requestChanges(String next, RunId run, RunId after, String comment) {
        if (status == WorkItemStatus.DONE) {
            return false;
        }
        var awaited = runId;
        var reviewed = stage;
        var mayRequest = enterStage(next, run, after);
        if (!Objects.equals(awaited, runId)) {
            clarifications.add(Clarification.requestedChange(reviewed, comment));
            reworkRounds = 0;
        }
        return mayRequest;
    }

    /**
     * The last stage, and its gate, passed with the run {@code run}, and the change is to become a pull request.
     * Returns whether delivery may be requested: not if the work item waits for another run, has ended, is
     * blocked or is in delivery already, so that a repeated call records nothing.
     */
    public boolean awaitDelivery(RunId run) {
        if (status == WorkItemStatus.CANCELLED
                || status == WorkItemStatus.DONE
                || status == WorkItemStatus.BLOCKED
                || status == WorkItemStatus.DELIVERING
                || !awaits(run)) {
            return false;
        }
        status = WorkItemStatus.DELIVERING;
        delivering = true;
        dueStage = null;
        awaitingApproval = false;
        publishEvent(DeliveryRequestedEvent.of(id, run));
        return true;
    }

    /** The last stage succeeded with the run {@code run}, or its pull request is open. */
    public void complete(RunId run) {
        if (status == WorkItemStatus.CANCELLED || !awaits(run)) {
            return;
        }
        status = WorkItemStatus.DONE;
        blockedReason = null;
        dueStage = null;
        awaitingApproval = false;
        delivering = false;
    }

    /** The run {@code run} failed. */
    public void block(RunId run, String reason) {
        if (status == WorkItemStatus.CANCELLED || !awaits(run)) {
            return;
        }
        requireOpen();
        status = WorkItemStatus.BLOCKED;
        blockedReason = reason;
        awaitingApproval = false;
    }

    /**
     * Runs the blocked stage again, and allows the full number of rework rounds again. A work item that was
     * blocked in delivery requests delivery again, with the same run and no agent.
     */
    public void retry() {
        requireStatus(WorkItemStatus.BLOCKED);
        if (delivering) {
            status = WorkItemStatus.DELIVERING;
            blockedReason = null;
            publishEvent(DeliveryRequestedEvent.of(id, runId));
            return;
        }
        status = WorkItemStatus.IN_PROGRESS;
        blockedReason = null;
        reworkRounds = 0;
        requestStage(stage);
    }

    /** Keeps what a person says about the block, and runs the blocked stage again. */
    public void answer(String answer) {
        requireStatus(WorkItemStatus.BLOCKED);
        if (delivering) {
            // No agent would read it.
            throw new ActionNotAllowedException(status);
        }
        clarifications.add(new Clarification(stage, blockedReason, answer));
        retry();
    }

    /** Ends the work for good. Repeating it has no effect. */
    public void cancel() {
        if (status == WorkItemStatus.CANCELLED) {
            return;
        }
        if (status == WorkItemStatus.DONE) {
            throw new ActionNotAllowedException(status);
        }
        status = WorkItemStatus.CANCELLED;
        blockedReason = null;
        dueStage = null;
        awaitingApproval = false;
        delivering = false;
        publishEvent(WorkItemCancelledEvent.of(id));
    }

    /** Holds back the next stage. A run that was already requested goes on. */
    public void pause() {
        requireStatus(WorkItemStatus.RECEIVED, WorkItemStatus.IN_PROGRESS, WorkItemStatus.AWAITING_APPROVAL);
        status = WorkItemStatus.PAUSED;
    }

    /** Requests the stage that became due during the pause, if there is one. */
    public void resume() {
        requireStatus(WorkItemStatus.PAUSED);
        if (dueStage == null) {
            if (awaitingApproval) {
                status = WorkItemStatus.AWAITING_APPROVAL;
                return;
            }
            status = stage == null ? WorkItemStatus.RECEIVED : WorkItemStatus.IN_PROGRESS;
            return;
        }
        status = WorkItemStatus.IN_PROGRESS;
        stage = dueStage;
        dueStage = null;
        requestStage(stage);
    }

    /** A new run ID, so that what is still to come about earlier runs is ignored. */
    private void requestStage(String requested) {
        runId = new RunId(UUID.randomUUID());
        publishEvent(StageRequestedEvent.of(id, requested, runId));
    }

    /** Work items from before the run ID was stored have none; they accept the outcome of any run. */
    private boolean awaits(RunId run) {
        return runId == null || runId.equals(run);
    }

    private void requireStatus(WorkItemStatus... allowed) {
        if (!Arrays.asList(allowed).contains(status)) {
            throw new ActionNotAllowedException(status);
        }
    }

    private void requireOpen() {
        if (status == WorkItemStatus.DONE) {
            throw new IllegalStateException("Work item " + id + " is already done");
        }
    }

    public WorkItemId id() {
        return id;
    }

    public UUID intentId() {
        return intentId;
    }

    public String repository() {
        return repository;
    }

    public String description() {
        return description;
    }

    /** The version of the workflow that was current when the intent was accepted. It never changes. */
    public WorkflowRef workflow() {
        return workflow;
    }

    public WorkItemStatus status() {
        return status;
    }

    /** Null until the first stage starts. */
    public String stage() {
        return stage;
    }

    /** Set only while the work item is blocked. */
    public String blockedReason() {
        return blockedReason;
    }

    /** The run whose outcome the work item waits for. Null before the first stage. */
    public RunId runId() {
        return runId;
    }

    /** The stage that waits for the pause to end, or null. */
    public String dueStage() {
        return dueStage;
    }

    /** True from the request for delivery until the work item is done; also while it is blocked in delivery. */
    public boolean delivering() {
        return delivering;
    }

    /** Also true while a work item that awaits approval is paused. */
    public boolean awaitingApproval() {
        return awaitingApproval;
    }

    /**
     * The returns to an earlier stage since the start, or since a person last retried, answered or asked for
     * changes.
     */
    public int reworkRounds() {
        return reworkRounds;
    }

    /** Oldest first. */
    public List<Clarification> clarifications() {
        return List.copyOf(clarifications);
    }
}
