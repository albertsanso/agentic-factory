package dev.asf.agentexecution.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** An approval was withdrawn. Other contexts see it as {@code ExternalToolWithdrawn}. */
public class ExternalToolWithdrawnEvent extends DomainEvent {

    private final String tool;
    private final String digest;
    private final String actor;

    private ExternalToolWithdrawnEvent(String tool, String digest, String actor) {
        super(ZonedDateTime.now(), tool);
        this.tool = tool;
        this.digest = digest;
        this.actor = actor;
    }

    public static ExternalToolWithdrawnEvent of(String tool, String digest, String actor) {
        return new ExternalToolWithdrawnEvent(tool, digest, actor);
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
