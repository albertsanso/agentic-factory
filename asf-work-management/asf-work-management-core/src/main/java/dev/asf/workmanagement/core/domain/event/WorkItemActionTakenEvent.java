package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.WorkItemAction;
import java.time.ZonedDateTime;
import java.util.Objects;
import org.albertsanso.commons.event.DomainEvent;

/** A person did something to a work item, and it took effect. Other contexts see it as {@code WorkItemActionTaken}. */
public class WorkItemActionTakenEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final WorkItemAction action;
    private final String actor;

    private WorkItemActionTakenEvent(WorkItemId workItemId, WorkItemAction action, String actor) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.action = action;
        this.actor = Objects.requireNonNull(actor, "actor must not be null");
    }

    public static WorkItemActionTakenEvent of(WorkItemId workItemId, WorkItemAction action, String actor) {
        return new WorkItemActionTakenEvent(workItemId, action, actor);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public WorkItemAction action() {
        return action;
    }

    public String actor() {
        return actor;
    }
}
