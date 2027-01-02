package dev.asf.operations.core.application.prepareincident;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Reads what was deployed before an incident and starts its analysis. Repeating it starts nothing further. */
public class PrepareIncidentCommand extends DomainCommand {

    private final UUID incidentId;

    public PrepareIncidentCommand(UUID incidentId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.incidentId = incidentId;
    }

    public UUID incidentId() {
        return incidentId;
    }
}
