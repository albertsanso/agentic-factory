package dev.asf.operations.core.application.startaction;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Starts the agreed action of an incident, at most once. */
public class StartActionCommand extends DomainCommand {

    private final UUID incidentId;

    public StartActionCommand(UUID incidentId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.incidentId = incidentId;
    }

    public UUID incidentId() {
        return incidentId;
    }
}
