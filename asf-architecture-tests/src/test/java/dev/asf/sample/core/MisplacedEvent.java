package dev.asf.sample.core;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A domain event outside domain.event. */
public class MisplacedEvent extends DomainEvent {
    public MisplacedEvent() {
        super(ZonedDateTime.now(), "id");
    }
}
