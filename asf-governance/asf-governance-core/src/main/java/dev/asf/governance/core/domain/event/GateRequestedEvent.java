package dev.asf.governance.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

public class GateRequestedEvent extends DomainEvent {

    private final UUID gateId;
    private final WorkItemId workItemId;
    private final String stage;

    private GateRequestedEvent(UUID gateId, WorkItemId workItemId, String stage) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
        this.workItemId = workItemId;
        this.stage = stage;
    }

    public static GateRequestedEvent of(UUID gateId, WorkItemId workItemId, String stage) {
        return new GateRequestedEvent(gateId, workItemId, stage);
    }

    public UUID gateId() {
        return gateId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }
}
