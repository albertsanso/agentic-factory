package dev.asf.agentexecution.core.domain.event;

import java.time.ZonedDateTime;
import java.util.List;
import org.albertsanso.commons.event.DomainEvent;

/** A person published a version. Other contexts see it as {@code AgentVersionPublished}. */
public class AgentVersionPublishedEvent extends DomainEvent {

    private final String role;
    private final String version;
    private final String base;
    private final List<String> changedSettings;
    private final boolean waiting;
    private final String actor;

    private AgentVersionPublishedEvent(
            String role, String version, String base, List<String> changedSettings, boolean waiting, String actor) {
        super(ZonedDateTime.now(), role + "@" + version);
        this.role = role;
        this.version = version;
        this.base = base;
        this.changedSettings = List.copyOf(changedSettings);
        this.waiting = waiting;
        this.actor = actor;
    }

    public static AgentVersionPublishedEvent of(
            String role, String version, String base, List<String> changedSettings, boolean waiting, String actor) {
        return new AgentVersionPublishedEvent(role, version, base, changedSettings, waiting, actor);
    }

    public String role() {
        return role;
    }

    public String version() {
        return version;
    }

    public String base() {
        return base;
    }

    public List<String> changedSettings() {
        return changedSettings;
    }

    public boolean waiting() {
        return waiting;
    }

    public String actor() {
        return actor;
    }
}
