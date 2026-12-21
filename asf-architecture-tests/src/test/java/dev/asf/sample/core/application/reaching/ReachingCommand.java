package dev.asf.sample.core.application.reaching;

import java.time.ZonedDateTime;
import org.albertsanso.commons.command.DomainCommand;

/** The message of a handler that uses another use case. */
public class ReachingCommand extends DomainCommand {
    public ReachingCommand() {
        super(ZonedDateTime.now(), "id");
    }
}
