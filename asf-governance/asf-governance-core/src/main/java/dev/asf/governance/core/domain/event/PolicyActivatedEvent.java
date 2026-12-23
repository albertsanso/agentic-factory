package dev.asf.governance.core.domain.event;

import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** A policy version became the active one. Other contexts see it as {@code PolicyActivated}. */
public class PolicyActivatedEvent extends DomainEvent {

    private final String version;
    private final String previous;
    private final String actor;

    private PolicyActivatedEvent(String version, String previous, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.version = Objects.requireNonNull(version, "version must not be null");
        this.previous = previous;
        this.actor = Objects.requireNonNull(actor, "actor must not be null");
    }

    public static PolicyActivatedEvent of(String version, String previous, String actor) {
        return new PolicyActivatedEvent(version, previous, actor);
    }

    public String version() {
        return version;
    }

    /** Null for the first activation, which the system makes. */
    public String previous() {
        return previous;
    }

    public String actor() {
        return actor;
    }
}
