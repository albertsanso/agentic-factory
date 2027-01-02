package dev.asf.operations.core.application.starthotfix;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Answers with the {@code WorkItemId} of the new work; fails with an {@code IncidentRejection}. */
public class StartHotfixCommand extends DomainCommand {

    private final UUID incidentId;
    private final String person;

    public StartHotfixCommand(UUID incidentId, String person) {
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
