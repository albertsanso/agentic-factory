package dev.asf.operations.core.application.checkrecovery;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Compares the signals after the actions whose time has come with those before their incidents. */
public class CheckRecoveryCommand extends DomainCommand {

    public CheckRecoveryCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
