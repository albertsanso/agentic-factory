package dev.asf.agentexecution.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A definition was approved. Other contexts see it as {@code ExternalToolApproved}. */
public class ExternalToolApprovedEvent extends DomainEvent {

    private final String tool;
    private final String digest;
    private final String actor;

    private ExternalToolApprovedEvent(String tool, String digest, String actor) {
        super(ZonedDateTime.now(), tool);
        this.tool = tool;
        this.digest = digest;
        this.actor = actor;
    }

    public static ExternalToolApprovedEvent of(String tool, String digest, String actor) {
        return new ExternalToolApprovedEvent(tool, digest, actor);
    }

    public String tool() {
        return tool;
    }

    public String digest() {
        return digest;
    }

    public String actor() {
        return actor;
    }
}
