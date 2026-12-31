package dev.asf.workmanagement.core.application.claimcampaignsearch;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Claims the next search that waits. Answers with at most one {@code SearchTask}. */
public class ClaimCampaignSearchCommand extends DomainCommand {

    public ClaimCampaignSearchCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
