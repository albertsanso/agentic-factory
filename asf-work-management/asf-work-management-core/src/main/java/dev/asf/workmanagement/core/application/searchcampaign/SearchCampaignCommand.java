package dev.asf.workmanagement.core.application.searchcampaign;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Searches all repositories again. */
public class SearchCampaignCommand extends DomainCommand {

    private final UUID campaign;
    private final long revision;

    public SearchCampaignCommand(UUID campaign, long revision) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.campaign = campaign;
        this.revision = revision;
    }

    public UUID campaign() {
        return campaign;
    }

    public long revision() {
        return revision;
    }
}
