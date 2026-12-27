package dev.asf.preview.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A preview ended or failed. */
public class PreviewEndedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String reason;
    private final String stoppedBy;

    private PreviewEndedEvent(WorkItemId workItemId, String reason, String stoppedBy) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.reason = reason;
        this.stoppedBy = stoppedBy;
    }

    public static PreviewEndedEvent of(WorkItemId workItemId, String reason, String stoppedBy) {
        return new PreviewEndedEvent(workItemId, reason, stoppedBy);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String reason() {
        return reason;
    }

    public String stoppedBy() {
        return stoppedBy;
    }
}
