package dev.asf.agentexecution.core.application.approveexternaltool;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * A person approves the definition that they read, and confirms that the tool only reads. Fails with an
 * {@code ExternalToolRejection}.
 */
public class ApproveExternalToolCommand extends DomainCommand {

    private final String tool;
    private final String digest;
    private final boolean readOnly;
    private final String reason;
    private final String actor;

    public ApproveExternalToolCommand(String tool, String digest, boolean readOnly, String reason, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.tool = tool;
        this.digest = digest;
        this.readOnly = readOnly;
        this.reason = reason;
        this.actor = actor;
    }

    public String tool() {
        return tool;
    }

    public String digest() {
        return digest;
    }

    public boolean readOnly() {
        return readOnly;
    }

    public String reason() {
        return reason;
    }

    public String actor() {
        return actor;
    }
}
