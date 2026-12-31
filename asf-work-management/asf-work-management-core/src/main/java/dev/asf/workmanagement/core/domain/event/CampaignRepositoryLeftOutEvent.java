package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** Somebody left a waiting repository out of a campaign. */
public class CampaignRepositoryLeftOutEvent extends DomainEvent {

    private final UUID campaign;
    private final String repository;
    private final String actor;

    private CampaignRepositoryLeftOutEvent(UUID campaign, String repository, String actor) {
        super(ZonedDateTime.now(), campaign.toString());
        this.campaign = campaign;
        this.repository = repository;
        this.actor = actor;
    }

    public static CampaignRepositoryLeftOutEvent of(UUID campaign, String repository, String actor) {
        return new CampaignRepositoryLeftOutEvent(campaign, repository, actor);
    }

    public UUID campaign() {
        return campaign;
    }

    public String repository() {
        return repository;
    }

    public String actor() {
        return actor;
    }
}
