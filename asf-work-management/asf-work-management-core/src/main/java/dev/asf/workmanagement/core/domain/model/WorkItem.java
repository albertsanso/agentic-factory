package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.event.IntentReceivedEvent;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/** Aggregate root: owns the lifecycle state of one unit of delivery. */
public class WorkItem extends Entity {

    private final WorkItemId id;
    private final UUID intentId;
    private final String repository;
    private final String description;
    private WorkItemStatus status;
    private String stage;
    private String blockedReason;

    private WorkItem(
            WorkItemId id,
            UUID intentId,
            String repository,
            String description,
            WorkItemStatus status,
            String stage,
            String blockedReason) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.intentId = Objects.requireNonNull(intentId, "intentId must not be null");
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.description = Objects.requireNonNull(description, "description must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.stage = stage;
        this.blockedReason = blockedReason;
    }

    /** The work that a new intent asks for. */
    public static WorkItem createNew(Intent intent) {
        var workItem = new WorkItem(
                new WorkItemId(UUID.randomUUID()),
                intent.id(),
                intent.repository(),
                intent.text(),
                WorkItemStatus.RECEIVED,
                null,
                null);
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
            String blockedReason) {
        return new WorkItem(id, intentId, repository, description, status, stage, blockedReason);
    }

    public void enterStage(String next) {
        requireOpen();
        status = WorkItemStatus.IN_PROGRESS;
        stage = next;
        blockedReason = null;
    }

    public void complete() {
        status = WorkItemStatus.DONE;
        blockedReason = null;
    }

    public void block(String reason) {
        requireOpen();
        status = WorkItemStatus.BLOCKED;
        blockedReason = reason;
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
}
