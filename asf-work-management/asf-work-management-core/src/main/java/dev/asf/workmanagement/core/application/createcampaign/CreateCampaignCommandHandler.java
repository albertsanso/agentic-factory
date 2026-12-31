package dev.asf.workmanagement.core.application.createcampaign;

import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.ConfiguredRepositories;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import java.time.Clock;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CreateCampaignCommandHandler extends DomainCommandHandler<CreateCampaignCommand> {

    private final CampaignRepository campaigns;
    private final ConfiguredRepositories configured;
    private final Clock clock;
    private final CampaignLimits defaults;

    public CreateCampaignCommandHandler(CampaignRepository campaigns, ConfiguredRepositories configured, Clock clock, CampaignLimits defaults) {
        this.campaigns = campaigns;
        this.configured = configured;
        this.clock = clock;
        this.defaults = defaults;
    }

    @Override
    public DomainCommandResponse handle(CreateCampaignCommand command) {
        return CampaignRefusedException.answer(() -> {
            var repositories = configured.all();
            return campaigns.locked(() -> {
                var campaign = Campaign.create(
                        UUID.randomUUID(), command.description(), defaults, repositories, command.actor(),
                        clock.instant());
                campaigns.save(campaign);
                return campaign.id();
            });
        });
    }
}
