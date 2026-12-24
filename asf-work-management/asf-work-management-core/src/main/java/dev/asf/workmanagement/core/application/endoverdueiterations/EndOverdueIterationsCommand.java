package dev.asf.workmanagement.core.application.endoverdueiterations;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Moves every active iteration whose time is over into review. Answers with their number. */
public class EndOverdueIterationsCommand extends DomainCommand {

    public EndOverdueIterationsCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
