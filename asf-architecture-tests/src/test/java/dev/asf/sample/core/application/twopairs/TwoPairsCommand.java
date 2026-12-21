package dev.asf.sample.core.application.twopairs;

import java.time.ZonedDateTime;
import org.albertsanso.commons.command.DomainCommand;

/** Shares its package with a second message. */
public class TwoPairsCommand extends DomainCommand {
    public TwoPairsCommand() {
        super(ZonedDateTime.now(), "id");
    }
}
