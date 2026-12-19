package dev.asf.workmanagement.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The change of a finished work item is to become a pull request. Other contexts see it as {@code DeliveryRequested}. */
public class DeliveryRequestedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final RunId runId;

    private DeliveryRequestedEvent(WorkItemId workItemId, RunId runId) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.runId = runId;
    }

    public static DeliveryRequestedEvent of(WorkItemId workItemId, RunId runId) {
        return new DeliveryRequestedEvent(workItemId, runId);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }
}
