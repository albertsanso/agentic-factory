package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** Somebody started a campaign, which approves its brief. */
public class CampaignStartedEvent extends DomainEvent {

    private final UUID campaign;
    private final String actor;
    private final int repositories;
    private final String briefSha256;

    private CampaignStartedEvent(UUID campaign, String actor, int repositories, String briefSha256) {
        super(ZonedDateTime.now(), campaign.toString());
        this.campaign = campaign;
        this.actor = actor;
        this.repositories = repositories;
        this.briefSha256 = briefSha256;
    }

    public static CampaignStartedEvent of(UUID campaign, String actor, int repositories, String briefSha256) {
        return new CampaignStartedEvent(campaign, actor, repositories, briefSha256);
    }

    public UUID campaign() {
        return campaign;
    }

    public String actor() {
        return actor;
    }

    public int repositories() {
        return repositories;
    }

    public String briefSha256() {
        return briefSha256;
    }
}
