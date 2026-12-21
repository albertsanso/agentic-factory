package dev.asf.quality.core.domain.event;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

public class FindingAcceptedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String fingerprint;
    private final String actor;

    private FindingAcceptedEvent(WorkItemId workItemId, String fingerprint, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.fingerprint = fingerprint;
        this.actor = actor;
    }

    public static FindingAcceptedEvent of(WorkItemId workItemId, String fingerprint, String actor) {
        return new FindingAcceptedEvent(workItemId, fingerprint, actor);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public String actor() {
        return actor;
    }
}
