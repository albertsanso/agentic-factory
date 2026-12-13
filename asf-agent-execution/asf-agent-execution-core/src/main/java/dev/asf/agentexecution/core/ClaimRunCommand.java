package dev.asf.agentexecution.core;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Takes the next run. Answers with {@link RunClaim}, or fails if there is none. */
public class ClaimRunCommand extends DomainCommand {

    public ClaimRunCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
