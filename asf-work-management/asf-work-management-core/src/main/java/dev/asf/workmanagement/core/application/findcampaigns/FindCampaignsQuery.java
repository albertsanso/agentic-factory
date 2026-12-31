package dev.asf.workmanagement.core.application.findcampaigns;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with every campaign as {@code CampaignSummary}, newest first. */
public class FindCampaignsQuery extends DomainQuery {

    public FindCampaignsQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
