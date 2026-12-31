package dev.asf.workmanagement.core.application.findcampaign;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code CampaignDetails}, and fails if there is none. */
public class FindCampaignQuery extends DomainQuery {

    private final UUID campaign;

    public FindCampaignQuery(UUID campaign) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.campaign = campaign;
    }

    public UUID campaign() {
        return campaign;
    }
}
