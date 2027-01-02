package dev.asf.operations.core.domain.event;

import dev.asf.operations.core.domain.model.Incident;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

public class ActionRefusedEvent extends DomainEvent {

    private final transient Incident incident;
    private final String action;

    public ActionRefusedEvent(Incident incident, String action) {
        super(ZonedDateTime.now(), incident.id().toString());
        this.incident = incident;
        this.action = action;
    }

    public Incident incident() {
        return incident;
    }

    public String action() {
        return action;
    }
}
