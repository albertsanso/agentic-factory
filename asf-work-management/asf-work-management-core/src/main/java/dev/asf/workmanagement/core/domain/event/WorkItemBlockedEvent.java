package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.BlockCause;
import java.time.ZonedDateTime;
import java.util.List;
import org.albertsanso.commons.event.DomainEvent;

/** A work item needs a person. Other contexts see it as {@code WorkItemBlocked}. */
public class WorkItemBlockedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String repository;
    private final BlockCause cause;
    private final List<String> roundsUsedBy;

    private WorkItemBlockedEvent(WorkItemId workItemId, String repository, BlockCause cause, List<String> roundsUsedBy) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.repository = repository;
        this.cause = cause;
        this.roundsUsedBy = List.copyOf(roundsUsedBy);
    }

    public static WorkItemBlockedEvent of(
            WorkItemId workItemId, String repository, BlockCause cause, List<String> roundsUsedBy) {
        return new WorkItemBlockedEvent(workItemId, repository, cause, roundsUsedBy);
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

    /** The agent roles that took part in the rework rounds if these are used up; otherwise empty. */
    public List<String> roundsUsedBy() {
        return roundsUsedBy;
    }
}
