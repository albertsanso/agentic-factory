package dev.asf.workmanagement.core.application.leaveoutrepository;

import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class LeaveOutRepositoryCommandHandler extends DomainCommandHandler<LeaveOutRepositoryCommand> {

    private final CampaignRepository campaigns;

    public LeaveOutRepositoryCommandHandler(CampaignRepository campaigns) {
        this.campaigns = campaigns;
    }

    @Override
    public DomainCommandResponse handle(LeaveOutRepositoryCommand command) {
        return CampaignRefusedException.answer(() -> campaigns.locked(() -> {
            var campaign = campaigns.find(command.campaign()).orElseThrow(CampaignRefusedException::unknown);
            campaign.requireRevision(command.revision());
            campaign.leaveOut(command.repository(), command.actor());
            campaigns.save(campaign);
            return campaign.id();
        }));
    }
}
