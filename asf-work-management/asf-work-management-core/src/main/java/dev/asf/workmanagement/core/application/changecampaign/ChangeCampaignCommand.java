package dev.asf.workmanagement.core.application.changecampaign;

import dev.asf.workmanagement.core.domain.model.Campaign;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Changes what a campaign says; after its start only the budget. */
public class ChangeCampaignCommand extends DomainCommand {

    private final UUID campaign;
    private final long revision;
    private final Campaign.Description description;

    public ChangeCampaignCommand(UUID campaign, long revision, Campaign.Description description) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.campaign = campaign;
        this.revision = revision;
        this.description = description;
    }

    public UUID campaign() {
        return campaign;
    }

    public long revision() {
        return revision;
    }

    public Campaign.Description description() {
        return description;
    }
}
