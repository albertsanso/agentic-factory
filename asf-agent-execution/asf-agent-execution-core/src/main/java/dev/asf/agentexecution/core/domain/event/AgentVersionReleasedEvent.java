package dev.asf.agentexecution.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A person released a version. Other contexts see it as {@code AgentVersionReleased}. */
public class AgentVersionReleasedEvent extends DomainEvent {

    private final String role;
    private final String version;
    private final String actor;
    private final boolean evaluated;

    private AgentVersionReleasedEvent(String role, String version, String actor, boolean evaluated) {
        super(ZonedDateTime.now(), role + "@" + version);
        this.role = role;
        this.version = version;
        this.actor = actor;
        this.evaluated = evaluated;
    }

    public static AgentVersionReleasedEvent of(String role, String version, String actor, boolean evaluated) {
        return new AgentVersionReleasedEvent(role, version, actor, evaluated);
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

    public boolean evaluated() {
        return evaluated;
    }
}
