package dev.asf.workmanagement.core.application.searchcampaign;

import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.ConfiguredRepositories;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SearchCampaignCommandHandler extends DomainCommandHandler<SearchCampaignCommand> {

    private final CampaignRepository campaigns;
    private final ConfiguredRepositories configured;

    public SearchCampaignCommandHandler(CampaignRepository campaigns, ConfiguredRepositories configured) {
        this.campaigns = campaigns;
        this.configured = configured;
    }

    @Override
    public DomainCommandResponse handle(SearchCampaignCommand command) {
        return CampaignRefusedException.answer(() -> {
            var repositories = configured.all();
            return campaigns.locked(() -> {
                var campaign =
                        campaigns.find(command.campaign()).orElseThrow(CampaignRefusedException::unknown);
                campaign.requireRevision(command.revision());
                campaign.searchAgain(repositories);
                campaigns.save(campaign);
                return campaign.id();
            });
        });
    }
}
