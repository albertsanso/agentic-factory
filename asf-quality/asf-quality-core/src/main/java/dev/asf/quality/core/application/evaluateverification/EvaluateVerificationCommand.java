package dev.asf.quality.core.application.evaluateverification;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Runs the checks of a claimed verification and records the result, or gives the claim back if a check can be tried again. */
public class EvaluateVerificationCommand extends DomainCommand {

    private final UUID verificationId;
    private final int attempt;

    public EvaluateVerificationCommand(UUID verificationId, int attempt) {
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
