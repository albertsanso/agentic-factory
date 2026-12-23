package dev.asf.quality.core.application.claimtrialgrading;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Claims a trial that waits to be graded; answers with a {@code TrialClaim}, or fails if none. */
public class ClaimTrialGradingCommand extends DomainCommand {

    public ClaimTrialGradingCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
