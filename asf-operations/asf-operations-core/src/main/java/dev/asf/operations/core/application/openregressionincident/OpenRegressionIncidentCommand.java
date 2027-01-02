package dev.asf.operations.core.application.openregressionincident;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A check of a deployment reported a regression. Repeating it opens nothing further. */
public class OpenRegressionIncidentCommand extends DomainCommand {

    private final UUID checkId;

    public OpenRegressionIncidentCommand(UUID checkId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.checkId = checkId;
    }

    public UUID checkId() {
        return checkId;
    }
}
