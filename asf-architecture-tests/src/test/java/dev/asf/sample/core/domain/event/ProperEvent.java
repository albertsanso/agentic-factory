package dev.asf.sample.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** Breaks no rule. */
public class ProperEvent extends DomainEvent {
    public ProperEvent() {
        super(ZonedDateTime.now(), "id");
    }
}
