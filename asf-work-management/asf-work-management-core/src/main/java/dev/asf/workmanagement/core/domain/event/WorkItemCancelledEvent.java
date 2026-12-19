package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import java.time.Instant;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A work item was cancelled. Other contexts see it as {@code WorkItemCancelled}. */
public class WorkItemCancelledEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String repository;
    private final WorkflowRef workflow;
    private final Instant receivedAt;

    private WorkItemCancelledEvent(WorkItemId workItemId, String repository, WorkflowRef workflow, Instant receivedAt) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.repository = repository;
        this.workflow = workflow;
        this.receivedAt = receivedAt;
    }

    public static WorkItemCancelledEvent of(WorkItemId workItemId, String repository, WorkflowRef workflow, Instant receivedAt) {
        return new WorkItemCancelledEvent(workItemId, repository, workflow, receivedAt);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String repository() {
        return repository;
    }

    public WorkflowRef workflow() {
        return workflow;
    }

    public Instant receivedAt() {
        return receivedAt;
    }
}
