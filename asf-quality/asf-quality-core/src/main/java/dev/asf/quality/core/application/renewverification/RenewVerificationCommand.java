package dev.asf.quality.core.application.renewverification;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Extends the lease of a claim. */
public class RenewVerificationCommand extends DomainCommand {

    private final UUID verificationId;
    private final int attempt;

    public RenewVerificationCommand(UUID verificationId, int attempt) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.verificationId = verificationId;
        this.attempt = attempt;
    }

    public UUID verificationId() {
        return verificationId;
    }

    public int attempt() {
        return attempt;
    }
}
