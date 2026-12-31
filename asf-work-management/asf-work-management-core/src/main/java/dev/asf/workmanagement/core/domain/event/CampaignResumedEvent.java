package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** Somebody resumed a stopped campaign. */
public class CampaignResumedEvent extends DomainEvent {

    private final UUID campaign;
    private final String actor;
    private final int excused;

    private CampaignResumedEvent(UUID campaign, String actor, int excused) {
        super(ZonedDateTime.now(), campaign.toString());
        this.campaign = campaign;
        this.actor = actor;
        this.excused = excused;
    }

    public static CampaignResumedEvent of(UUID campaign, String actor, int excused) {
        return new CampaignResumedEvent(campaign, actor, excused);
    }

    public UUID campaign() {
        return campaign;
    }

    public String actor() {
        return actor;
    }

    public int excused() {
        return excused;
    }
}
