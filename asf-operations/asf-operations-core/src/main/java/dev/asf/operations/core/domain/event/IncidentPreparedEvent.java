package dev.asf.operations.core.domain.event;

import dev.asf.operations.core.domain.model.Incident;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

public class IncidentPreparedEvent extends DomainEvent {

    private final transient Incident incident;

    public IncidentPreparedEvent(Incident incident) {
        super(ZonedDateTime.now(), incident.id().toString());
        this.incident = incident;
    }

    public Incident incident() {
        return incident;
    }
}
