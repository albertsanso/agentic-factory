package dev.asf.quality.core.application.removechecksandboxes;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Tries again to remove the sandboxes of checks whose removal failed. */
public class RemoveCheckSandboxesCommand extends DomainCommand {

    public RemoveCheckSandboxesCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
