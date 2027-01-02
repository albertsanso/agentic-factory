package dev.asf.operations.core.application.closeincident;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Fails with an {@code IncidentRejection}. Closing a closed one changes nothing. */
public class CloseIncidentCommand extends DomainCommand {

    private final UUID incidentId;
    private final String person;

    public CloseIncidentCommand(UUID incidentId, String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.incidentId = incidentId;
        this.person = person;
    }

    public UUID incidentId() {
        return incidentId;
    }

    public String person() {
        return person;
    }
}
