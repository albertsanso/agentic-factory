package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemStatus;
import java.util.UUID;

/** Aggregate root: owns the lifecycle state of one unit of delivery. */
public record WorkItem(
        WorkItemId id,
        UUID intentId,
        String repository,
        String description, WorkItemStatus status,
        String stage,
        String blockedReason) {

    static WorkItem from(Intent intent) {
        return new WorkItem(
                new WorkItemId(UUID.randomUUID()),
                intent.id(),
                intent.repository(),
                intent.text(),
                WorkItemStatus.RECEIVED,
                null,
                null);
    }

    WorkItem enterStage(String next) {
        requireOpen();
        return new WorkItem(id, intentId, repository, description, WorkItemStatus.IN_PROGRESS, next, null);
    }

    WorkItem complete() {
        if (status == WorkItemStatus.DONE) {
            return this;
        }
        requireOpen();
        return new WorkItem(id, intentId, repository, description, WorkItemStatus.DONE, stage, null);
    }

    WorkItem block(String reason) {
        requireOpen();
        return new WorkItem(id, intentId, repository, description, WorkItemStatus.BLOCKED, stage, reason);
    }

    private void requireOpen() {
        if (status == WorkItemStatus.DONE) {
            throw new IllegalStateException("Work item " + id + " is already done");
        }
    }
}
