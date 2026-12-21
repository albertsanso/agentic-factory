package dev.asf.sample.core.application.proper;

import java.time.ZonedDateTime;
import org.albertsanso.commons.command.DomainCommand;

/** Breaks no rule. */
public class ProperCommand extends DomainCommand {
    public ProperCommand() {
        super(ZonedDateTime.now(), "id");
    }
}
