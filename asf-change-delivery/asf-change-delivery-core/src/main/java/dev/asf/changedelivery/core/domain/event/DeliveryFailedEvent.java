package dev.asf.changedelivery.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** Delivery failed in a way that repeating it cannot fix. */
public class DeliveryFailedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final RunId runId;
    private final String reason;

    private DeliveryFailedEvent(WorkItemId workItemId, RunId runId, String reason) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.runId = runId;
        this.reason = reason;
    }

    public static DeliveryFailedEvent of(WorkItemId workItemId, RunId runId, String reason) {
        return new DeliveryFailedEvent(workItemId, runId, reason);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public String reason() {
        return reason;
    }
}
