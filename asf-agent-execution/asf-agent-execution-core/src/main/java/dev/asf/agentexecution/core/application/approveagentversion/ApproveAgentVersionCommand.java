package dev.asf.agentexecution.core.application.approveagentversion;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Lets runs use a version that waits. Fails with a {@code VersionRejection}, having changed nothing. */
public class ApproveAgentVersionCommand extends DomainCommand {

    private final String role;
    private final String version;
    private final String actor;

    public ApproveAgentVersionCommand(String role, String version, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.version = version;
        this.actor = actor;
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
