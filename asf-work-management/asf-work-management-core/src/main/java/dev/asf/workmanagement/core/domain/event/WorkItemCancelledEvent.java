package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A work item was cancelled. Other contexts see it as {@code WorkItemCancelled}. */
public class WorkItemCancelledEvent extends DomainEvent {

    private final WorkItemId workItemId;

    private WorkItemCancelledEvent(WorkItemId workItemId) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
    }

    public static WorkItemCancelledEvent of(WorkItemId workItemId) {
        return new WorkItemCancelledEvent(workItemId);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
