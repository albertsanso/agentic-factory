package dev.asf.agentexecution.core.application.withdrawexternaltool;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A person withdraws the approval of a tool. Fails with an {@code ExternalToolRejection}. */
public class WithdrawExternalToolCommand extends DomainCommand {

    private final String tool;
    private final String reason;
    private final String actor;

    public WithdrawExternalToolCommand(String tool, String reason, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.tool = tool;
        this.reason = reason;
        this.actor = actor;
    }

    public String tool() {
        return tool;
    }

    public String reason() {
        return reason;
    }

    public String actor() {
        return actor;
    }
}
