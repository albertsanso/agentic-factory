package dev.asf.quality.core.application.gradetrial;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Grades a claimed trial. */
public class GradeTrialCommand extends DomainCommand {

    private final UUID evaluationId;
    private final UUID run;

    public GradeTrialCommand(UUID evaluationId, UUID run) {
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
