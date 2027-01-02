package dev.asf.operations.core.domain.event;

import dev.asf.operations.core.domain.model.Incident;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

public class IncidentReportedEvent extends DomainEvent {

    private final transient Incident incident;

    public IncidentReportedEvent(Incident incident) {
        super(ZonedDateTime.now(), incident.id().toString());
        this.incident = incident;
    }

    public Incident incident() {
        return incident;
    }
}
