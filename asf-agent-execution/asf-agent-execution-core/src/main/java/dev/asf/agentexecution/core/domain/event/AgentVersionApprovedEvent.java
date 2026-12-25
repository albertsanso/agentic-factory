package dev.asf.agentexecution.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A second person approved a version. Other contexts see it as {@code AgentVersionApproved}. */
public class AgentVersionApprovedEvent extends DomainEvent {

    private final String role;
    private final String version;
    private final String actor;

    private AgentVersionApprovedEvent(String role, String version, String actor) {
        super(ZonedDateTime.now(), role + "@" + version);
        this.role = role;
        this.version = version;
        this.actor = actor;
    }

    public static AgentVersionApprovedEvent of(String role, String version, String actor) {
        return new AgentVersionApprovedEvent(role, version, actor);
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
