package dev.asf.operations.core.domain.event;

import dev.asf.operations.core.domain.model.Incident;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

public class HotfixStartedEvent extends DomainEvent {

    private final transient Incident incident;
    private final UUID workItem;
    private final String person;

    public HotfixStartedEvent(Incident incident, UUID workItem, String person) {
        super(ZonedDateTime.now(), incident.id().toString());
        this.incident = incident;
        this.workItem = workItem;
        this.person = person;
    }

    public Incident incident() {
        return incident;
    }

    public UUID workItem() {
        return workItem;
    }

    public String person() {
        return person;
    }
}
