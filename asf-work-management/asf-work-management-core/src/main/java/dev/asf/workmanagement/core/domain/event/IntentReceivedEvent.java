package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A work item exists for a new intent. Other contexts see it as {@code IntentReceived}. */
public class IntentReceivedEvent extends DomainEvent {

    private final WorkItemId workItemId;

    private IntentReceivedEvent(WorkItemId workItemId) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
    }

    public static IntentReceivedEvent of(WorkItemId workItemId) {
        return new IntentReceivedEvent(workItemId);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
