package dev.asf.workmanagement.core.application.findcampaign;

import dev.asf.workmanagement.core.CampaignDetails;
import dev.asf.workmanagement.core.CampaignReader;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindCampaignQueryHandler extends DomainQueryHandler<FindCampaignQuery, CampaignDetails> {

    private final CampaignRepository campaigns;
    private final CampaignReader reader;

    public FindCampaignQueryHandler(CampaignRepository campaigns, CampaignReader reader) {
        this.campaigns = campaigns;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<CampaignDetails> handle(FindCampaignQuery query) {
        return campaigns.find(query.campaign())
                .map(campaign -> DomainQueryResponse.sucessResponse(reader.details(campaign)))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
