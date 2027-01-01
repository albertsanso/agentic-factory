package dev.asf.governance.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** Published as {@code MergeDrawn}. */
public class MergeDrawnEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final boolean drawn;

    private MergeDrawnEvent(WorkItemId workItemId, boolean drawn) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.drawn = drawn;
    }

    public static MergeDrawnEvent of(WorkItemId workItemId, boolean drawn) {
        return new MergeDrawnEvent(workItemId, drawn);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public boolean drawn() {
        return drawn;
    }
}
