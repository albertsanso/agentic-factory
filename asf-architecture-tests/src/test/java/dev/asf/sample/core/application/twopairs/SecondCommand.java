package dev.asf.sample.core.application.twopairs;

import java.time.ZonedDateTime;
import org.albertsanso.commons.command.DomainCommand;

/** The second message of its package. */
public class SecondCommand extends DomainCommand {
    public SecondCommand() {
        super(ZonedDateTime.now(), "id");
    }
}
