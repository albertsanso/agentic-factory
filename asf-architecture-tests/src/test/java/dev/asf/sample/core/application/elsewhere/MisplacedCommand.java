package dev.asf.sample.core.application.elsewhere;

import java.time.ZonedDateTime;
import org.albertsanso.commons.command.DomainCommand;

/** Named for another package. */
public class MisplacedCommand extends DomainCommand {
    public MisplacedCommand() {
        super(ZonedDateTime.now(), "id");
    }
}
