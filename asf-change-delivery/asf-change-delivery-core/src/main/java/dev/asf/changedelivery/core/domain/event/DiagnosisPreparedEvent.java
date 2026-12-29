package dev.asf.changedelivery.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The failed build is read and its code imported: the agent can start. */
public class DiagnosisPreparedEvent extends DomainEvent {

    private final WorkItemId workItemId;

    private DiagnosisPreparedEvent(WorkItemId workItemId) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
    }

    public static DiagnosisPreparedEvent of(WorkItemId workItemId) {
        return new DiagnosisPreparedEvent(workItemId);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
