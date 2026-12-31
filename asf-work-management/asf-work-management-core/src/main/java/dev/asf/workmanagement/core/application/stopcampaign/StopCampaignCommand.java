package dev.asf.workmanagement.core.application.stopcampaign;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Has a running campaign start nothing more. */
public class StopCampaignCommand extends DomainCommand {

    private final UUID campaign;
    private final long revision;
    private final String actor;
    private final String reason;

    public StopCampaignCommand(UUID campaign, long revision, String actor, String reason) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.campaign = campaign;
        this.revision = revision;
        this.actor = actor;
        this.reason = reason;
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

    public String reason() {
        return reason;
    }
}
