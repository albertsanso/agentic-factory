package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A work item exists for a new intent. Other contexts see it as {@code IntentReceived}. */
public class IntentReceivedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String requester;

    private IntentReceivedEvent(WorkItemId workItemId, String requester) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.requester = requester;
    }

    public static IntentReceivedEvent of(WorkItemId workItemId, String requester) {
        return new IntentReceivedEvent(workItemId, requester);
    }

    public String requester() {
        return requester;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
