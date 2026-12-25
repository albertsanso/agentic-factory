package dev.asf.agentexecution.core.application.publishagentversion;

import dev.asf.agentexecution.core.VersionChanges;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Publishes a version of a role that is made from the published version {@code base}. Answers with its number, or fails
 * with a {@code VersionRejection}, having stored nothing. */
public class PublishAgentVersionCommand extends DomainCommand {

    private final String role;
    private final String base;
    private final VersionChanges changes;
    private final String actor;
    private final String reason;

    public PublishAgentVersionCommand(
            String role, String base, VersionChanges changes, String actor, String reason) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.base = base;
        this.changes = changes;
        this.actor = actor;
        this.reason = reason == null || reason.isBlank() ? null : reason.strip();
    }

    public String role() {
        return role;
    }

    public String base() {
        return base;
    }

    public VersionChanges changes() {
        return changes;
    }

    public String actor() {
        return actor;
    }

    public String reason() {
        return reason;
    }
}
