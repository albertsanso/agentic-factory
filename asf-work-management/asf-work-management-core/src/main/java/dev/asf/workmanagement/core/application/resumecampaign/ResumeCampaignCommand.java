package dev.asf.workmanagement.core.application.resumecampaign;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Lets a stopped campaign start repositories again; the failures so far no longer count. */
public class ResumeCampaignCommand extends DomainCommand {

    private final UUID campaign;
    private final long revision;
    private final String actor;
    private final String reason;

    public ResumeCampaignCommand(UUID campaign, long revision, String actor, String reason) {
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
