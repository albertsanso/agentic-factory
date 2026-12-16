package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.domain.model.ReworkCause;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** Work returned to an earlier stage. Other contexts see it as {@code ReworkRoundStarted}. */
public class ReworkRoundStartedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String repository;
    private final WorkflowRef workflow;
    private final ReworkCause cause;

    private ReworkRoundStartedEvent(WorkItemId workItemId, String repository, WorkflowRef workflow, ReworkCause cause) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.repository = repository;
        this.workflow = workflow;
        this.cause = cause;
    }

    public static ReworkRoundStartedEvent of(WorkItemId workItemId, String repository, WorkflowRef workflow, ReworkCause cause) {
        return new ReworkRoundStartedEvent(workItemId, repository, workflow, cause);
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

    public ReworkCause cause() {
        return cause;
    }
}
