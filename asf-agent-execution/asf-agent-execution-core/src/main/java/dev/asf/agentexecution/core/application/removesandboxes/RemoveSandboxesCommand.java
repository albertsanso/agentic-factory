package dev.asf.agentexecution.core.application.removesandboxes;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Removes the sandboxes that no claim needs and whose removal is due. */
public class RemoveSandboxesCommand extends DomainCommand {

    public RemoveSandboxesCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
