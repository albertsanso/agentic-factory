package dev.asf.workmanagement.core.application.endcampaign;

import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.WorkItemAction;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class EndCampaignCommandHandler extends DomainCommandHandler<EndCampaignCommand> {

    private final CampaignRepository campaigns;
    private final WorkItemRepository workItems;

    public EndCampaignCommandHandler(CampaignRepository campaigns, WorkItemRepository workItems) {
        this.campaigns = campaigns;
        this.workItems = workItems;
    }

    @Override
    public DomainCommandResponse handle(EndCampaignCommand command) {
        return CampaignRefusedException.answer(() -> campaigns.locked(() -> {
            var campaign = campaigns.find(command.campaign()).orElseThrow(CampaignRefusedException::unknown);
            campaign.requireRevision(command.revision());
            campaign.end(command.actor(), command.cancelWork());
            if (command.cancelWork()) {
                for (var member : campaign.repositories()) {
                    if (member.workItem() != null) {
                        workItems.update(member.workItem(), workItem -> {
                            if (workItem.allowedActions().contains(WorkItemAction.CANCEL)) {
                                workItem.cancel(command.actor());
                            }
                        });
                    }
                }
            }
            campaigns.save(campaign);
            return campaign.id();
        }));
    }
}
