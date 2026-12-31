package dev.asf.workmanagement.core.application.startcampaign;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Starts a campaign, which approves its brief. */
public class StartCampaignCommand extends DomainCommand {

    private final UUID campaign;
    private final long revision;
    private final String actor;

    public StartCampaignCommand(UUID campaign, long revision, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.campaign = campaign;
        this.revision = revision;
        this.actor = actor;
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
}
