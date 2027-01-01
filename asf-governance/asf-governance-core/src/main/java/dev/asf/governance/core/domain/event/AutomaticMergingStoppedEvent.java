package dev.asf.governance.core.domain.event;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** Published as {@code AutomaticMergingStopped}. */
public class AutomaticMergingStoppedEvent extends DomainEvent {

    private final String actor;

    private AutomaticMergingStoppedEvent(String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.actor = actor;
    }

    public static AutomaticMergingStoppedEvent of(String actor) {
        return new AutomaticMergingStoppedEvent(actor);
    }

    public String actor() {
        return actor;
    }
}
