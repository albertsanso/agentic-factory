package dev.asf.workmanagement.core.application.changecampaign;

import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ChangeCampaignCommandHandler extends DomainCommandHandler<ChangeCampaignCommand> {

    private final CampaignRepository campaigns;

    public ChangeCampaignCommandHandler(CampaignRepository campaigns) {
        this.campaigns = campaigns;
    }

    @Override
    public DomainCommandResponse handle(ChangeCampaignCommand command) {
        return CampaignRefusedException.answer(() -> campaigns.locked(() -> {
            var campaign = campaigns.find(command.campaign()).orElseThrow(CampaignRefusedException::unknown);
            campaign.requireRevision(command.revision());
            campaign.change(command.description());
            campaigns.save(campaign);
            return campaign.id();
        }));
    }
}
