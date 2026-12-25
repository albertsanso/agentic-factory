package dev.asf.agentexecution.core.application.declineagentversion;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Keeps a version that waits from every run, for good. Fails with a {@code VersionRejection}, having changed nothing. */
public class DeclineAgentVersionCommand extends DomainCommand {

    private final String role;
    private final String version;
    private final String actor;
    private final String reason;

    public DeclineAgentVersionCommand(String role, String version, String actor, String reason) {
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
