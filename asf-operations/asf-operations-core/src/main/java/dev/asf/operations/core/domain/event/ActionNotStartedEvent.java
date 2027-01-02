package dev.asf.operations.core.domain.event;

import dev.asf.operations.core.domain.model.Incident;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** An agreed action failed to start, or nobody knows whether it did. */
public class ActionNotStartedEvent extends DomainEvent {

    private final transient Incident incident;

    public ActionNotStartedEvent(Incident incident) {
        super(ZonedDateTime.now(), incident.id().toString());
        this.incident = incident;
    }

    public Incident incident() {
        return incident;
    }
}
