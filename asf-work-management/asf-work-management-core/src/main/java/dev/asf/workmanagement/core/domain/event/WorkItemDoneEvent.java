package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import java.time.Instant;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A work item is done. Other contexts see it as {@code WorkItemDone}. */
public class WorkItemDoneEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String repository;
    private final WorkflowRef workflow;
    private final Instant receivedAt;

    private WorkItemDoneEvent(WorkItemId workItemId, String repository, WorkflowRef workflow, Instant receivedAt) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.repository = repository;
        this.workflow = workflow;
        this.receivedAt = receivedAt;
    }

    public static WorkItemDoneEvent of(WorkItemId workItemId, String repository, WorkflowRef workflow, Instant receivedAt) {
        return new WorkItemDoneEvent(workItemId, repository, workflow, receivedAt);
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
