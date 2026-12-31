package dev.asf.workmanagement.core.application.endcampaign;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Ends a campaign earlier, with or without cancelling its open work. */
public class EndCampaignCommand extends DomainCommand {

    private final UUID campaign;
    private final long revision;
    private final String actor;
    private final boolean cancelWork;

    public EndCampaignCommand(UUID campaign, long revision, String actor, boolean cancelWork) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.campaign = campaign;
        this.revision = revision;
        this.actor = actor;
        this.cancelWork = cancelWork;
    }

    public UUID campaign() {
        return campaign;
    }

    public long revision() {
        return revision;
    }

    public String actor() {
        return actor;
    }

    public boolean cancelWork() {
        return cancelWork;
    }
}
