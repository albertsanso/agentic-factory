package dev.asf.workmanagement.core.application.advancecampaigns;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Ends, stops and starts work of campaigns. Answers with the number of new work items. */
public class AdvanceCampaignsCommand extends DomainCommand {

    public AdvanceCampaignsCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
