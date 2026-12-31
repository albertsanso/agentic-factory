package dev.asf.workmanagement.core.application.stopcampaign;

import dev.asf.workmanagement.core.CampaignProgress;
import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.CampaignStates;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.StopCause;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class StopCampaignCommandHandler extends DomainCommandHandler<StopCampaignCommand> {

    private final CampaignRepository campaigns;
    private final CampaignStates states;

    public StopCampaignCommandHandler(CampaignRepository campaigns, CampaignStates states) {
        this.campaigns = campaigns;
        this.states = states;
    }

    @Override
    public DomainCommandResponse handle(StopCampaignCommand command) {
        return CampaignRefusedException.answer(() -> campaigns.locked(() -> {
            var campaign = campaigns.find(command.campaign()).orElseThrow(CampaignRefusedException::unknown);
            campaign.requireRevision(command.revision());
            var failures = CampaignProgress.failures(CampaignStates.targets(states.read(campaign)));
            campaign.stop(
                    StopCause.PERSON,
                    command.actor(),
                    command.reason(),
                    new Campaign.Figures(failures.failed(), failures.ended(), states.cost(campaign).usd()));
            campaigns.save(campaign);
            return campaign.id();
        }));
    }
}
