package dev.asf.operations.core.application.publishincidentreport;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The last stage of a work item passed. Answers whether it is an analysis of an incident, whose report it puts there. */
public class PublishIncidentReportCommand extends DomainCommand {

    private final UUID workItemId;

    public PublishIncidentReportCommand(UUID workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public UUID workItemId() {
        return workItemId;
    }
}
