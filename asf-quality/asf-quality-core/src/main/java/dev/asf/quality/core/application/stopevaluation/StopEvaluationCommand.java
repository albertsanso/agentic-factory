package dev.asf.quality.core.application.stopevaluation;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Stops a running evaluation: its runs are cancelled. */
public class StopEvaluationCommand extends DomainCommand {

    private final UUID evaluationId;

    public StopEvaluationCommand(UUID evaluationId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.evaluationId = evaluationId;
    }

    public UUID evaluationId() {
        return evaluationId;
    }
}
