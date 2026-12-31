package dev.asf.workmanagement.core.application.findcampaigns;

import dev.asf.workmanagement.core.CampaignReader;
import dev.asf.workmanagement.core.CampaignSummary;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindCampaignsQueryHandler extends DomainQueryHandler<FindCampaignsQuery, List<CampaignSummary>> {

    private final CampaignRepository campaigns;
    private final CampaignReader reader;

    public FindCampaignsQueryHandler(CampaignRepository campaigns, CampaignReader reader) {
        this.campaigns = campaigns;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<List<CampaignSummary>> handle(FindCampaignsQuery query) {
        return DomainQueryResponse.sucessResponse(
                campaigns.findAll().stream().map(reader::summary).toList());
    }
}
