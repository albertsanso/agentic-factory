package dev.asf.workmanagement.core.application.choosecampaigntargets;

import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ChooseCampaignTargetsCommandHandler extends DomainCommandHandler<ChooseCampaignTargetsCommand> {

    private final CampaignRepository campaigns;

    public ChooseCampaignTargetsCommandHandler(CampaignRepository campaigns) {
        this.campaigns = campaigns;
    }

    @Override
    public DomainCommandResponse handle(ChooseCampaignTargetsCommand command) {
        return CampaignRefusedException.answer(() -> campaigns.locked(() -> {
            var campaign = campaigns.find(command.campaign()).orElseThrow(CampaignRefusedException::unknown);
            campaign.requireRevision(command.revision());
            campaign.choose(command.targets(), command.pilot());
            campaigns.save(campaign);
            return campaign.id();
        }));
    }
}
