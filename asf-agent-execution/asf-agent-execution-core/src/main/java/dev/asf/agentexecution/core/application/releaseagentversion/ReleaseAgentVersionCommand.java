package dev.asf.agentexecution.core.application.releaseagentversion;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Releases a published version of a role, so that work that runs the role for the first time gets it. Fails with a
 * reason, having changed nothing. {@code reason} may be null.
 */
public class ReleaseAgentVersionCommand extends DomainCommand {

    private final String role;
    private final String version;
    private final String actor;
    private final String reason;

    public ReleaseAgentVersionCommand(String role, String version, String actor, String reason) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.version = version;
        this.actor = actor;
        this.reason = reason == null || reason.isBlank() ? null : reason.strip();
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

    public String reason() {
        return reason;
    }
}
