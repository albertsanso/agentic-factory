package dev.asf.governance.core.domain.event;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** Published as {@code AutomaticMergingResumed}. */
public class AutomaticMergingResumedEvent extends DomainEvent {

    private final String actor;

    private AutomaticMergingResumedEvent(String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.actor = actor;
    }

    public static AutomaticMergingResumedEvent of(String actor) {
        return new AutomaticMergingResumedEvent(actor);
    }

    public String actor() {
        return actor;
    }
}
