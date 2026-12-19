package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.BlockCause;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A work item needs a person. Other contexts see it as {@code WorkItemBlocked}. */
public class WorkItemBlockedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String repository;
    private final BlockCause cause;

    private WorkItemBlockedEvent(WorkItemId workItemId, String repository, BlockCause cause) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.repository = repository;
        this.cause = cause;
    }

    public static WorkItemBlockedEvent of(WorkItemId workItemId, String repository, BlockCause cause) {
        return new WorkItemBlockedEvent(workItemId, repository, cause);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String repository() {
        return repository;
    }

    public BlockCause cause() {
        return cause;
    }
}
