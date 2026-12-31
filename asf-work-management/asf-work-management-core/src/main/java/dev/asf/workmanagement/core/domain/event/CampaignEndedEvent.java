package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** A campaign ended: by a person, or with {@code actor} null because all its repositories had ended. */
public class CampaignEndedEvent extends DomainEvent {

    private final UUID campaign;
    private final String actor;
    private final boolean cancelledWork;

    private CampaignEndedEvent(UUID campaign, String actor, boolean cancelledWork) {
        super(ZonedDateTime.now(), campaign.toString());
        this.campaign = campaign;
        this.actor = actor;
        this.cancelledWork = cancelledWork;
    }

    public static CampaignEndedEvent of(UUID campaign, String actor, boolean cancelledWork) {
        return new CampaignEndedEvent(campaign, actor, cancelledWork);
    }

    public UUID campaign() {
        return campaign;
    }

    public String actor() {
        return actor;
    }

    public boolean cancelledWork() {
        return cancelledWork;
    }
}
