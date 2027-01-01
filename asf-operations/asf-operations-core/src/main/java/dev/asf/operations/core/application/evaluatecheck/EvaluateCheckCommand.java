package dev.asf.operations.core.application.evaluatecheck;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Decides a pending check, if its time has come. */
public class EvaluateCheckCommand extends DomainCommand {

    private final UUID checkId;

    public EvaluateCheckCommand(UUID checkId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.checkId = checkId;
    }

    public UUID checkId() {
        return checkId;
    }
}
