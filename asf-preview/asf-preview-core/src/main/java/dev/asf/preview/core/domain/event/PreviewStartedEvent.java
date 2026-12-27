package dev.asf.preview.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A person started a preview. */
public class PreviewStartedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String startedBy;

    private PreviewStartedEvent(WorkItemId workItemId, String startedBy) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.startedBy = startedBy;
    }

    public static PreviewStartedEvent of(WorkItemId workItemId, String startedBy) {
        return new PreviewStartedEvent(workItemId, startedBy);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String startedBy() {
        return startedBy;
    }
}
