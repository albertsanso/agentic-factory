package dev.asf.agentexecution.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A person declined a version for good. Other contexts see it as {@code AgentVersionDeclined}. */
public class AgentVersionDeclinedEvent extends DomainEvent {

    private final String role;
    private final String version;
    private final String actor;

    private AgentVersionDeclinedEvent(String role, String version, String actor) {
        super(ZonedDateTime.now(), role + "@" + version);
        this.role = role;
        this.version = version;
        this.actor = actor;
    }

    public static AgentVersionDeclinedEvent of(String role, String version, String actor) {
        return new AgentVersionDeclinedEvent(role, version, actor);
    }

    public String role() {
        return role;
    }

    public String version() {
        return version;
    }

    public String actor() {
        return actor;
    }
}
