package dev.asf.quality.core.application.claimverification;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Claims the next verification; answers with a {@code ClaimedVerification}, or null if none waits. */
public class ClaimVerificationCommand extends DomainCommand {


    public ClaimVerificationCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
