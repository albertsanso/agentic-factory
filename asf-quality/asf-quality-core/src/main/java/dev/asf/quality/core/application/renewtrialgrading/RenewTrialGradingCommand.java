package dev.asf.quality.core.application.renewtrialgrading;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Keeps the claim of a grading that still runs. */
public class RenewTrialGradingCommand extends DomainCommand {

    private final UUID evaluationId;
    private final UUID run;

    public RenewTrialGradingCommand(UUID evaluationId, UUID run) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.evaluationId = evaluationId;
        this.run = run;
    }

    public UUID evaluationId() {
        return evaluationId;
    }

    public UUID run() {
        return run;
    }
}
