package dev.asf.changedelivery.core.application.forgetbuilds;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Removes what was found about builds longer ago than it is kept. */
public class ForgetBuildsCommand extends DomainCommand {

    public ForgetBuildsCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
