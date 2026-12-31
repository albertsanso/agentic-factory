package dev.asf.workmanagement.core.application.resumecampaign;

import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.CampaignStates;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ResumeCampaignCommandHandler extends DomainCommandHandler<ResumeCampaignCommand> {

    private final CampaignRepository campaigns;
    private final CampaignStates states;

    public ResumeCampaignCommandHandler(CampaignRepository campaigns, CampaignStates states) {
        this.campaigns = campaigns;
        this.states = states;
    }

    @Override
    public DomainCommandResponse handle(ResumeCampaignCommand command) {
        return CampaignRefusedException.answer(() -> campaigns.locked(() -> {
            var campaign = campaigns.find(command.campaign()).orElseThrow(CampaignRefusedException::unknown);
            campaign.requireRevision(command.revision());
            var failed = states.read(campaign).stream()
                    .filter(read -> read.target().state().failed())
                    .map(read -> read.member().name())
                    .collect(Collectors.toSet());
            campaign.resume(command.actor(), command.reason(), states.cost(campaign).usd(), failed);
            campaigns.save(campaign);
            return campaign.id();
        }));
    }
}
