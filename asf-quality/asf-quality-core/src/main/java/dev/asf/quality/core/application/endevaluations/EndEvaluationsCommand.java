package dev.asf.quality.core.application.endevaluations;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Ends the evaluations that have no trial left, or whose cost reached their limit. */
public class EndEvaluationsCommand extends DomainCommand {

    public EndEvaluationsCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
