package dev.asf.agentexecution.core.domain.event;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** A person gave a version the new work of some repositories. Other contexts see it as {@code AgentCanaryStarted}. */
public class AgentCanaryStartedEvent extends DomainEvent {

    private final UUID canaryId;
    private final String role;
    private final String version;
    private final String actor;
    private final boolean evaluated;

    private AgentCanaryStartedEvent(UUID canaryId, String role, String version, String actor, boolean evaluated) {
        super(ZonedDateTime.now(), canaryId.toString());
        this.canaryId = canaryId;
        this.role = role;
        this.version = version;
        this.actor = actor;
        this.evaluated = evaluated;
    }

    public static AgentCanaryStartedEvent of(
            UUID canaryId, String role, String version, String actor, boolean evaluated) {
        return new AgentCanaryStartedEvent(canaryId, role, version, actor, evaluated);
    }

    public UUID canaryId() {
        return canaryId;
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
