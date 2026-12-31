package dev.asf.workmanagement.core.application.startcampaign;

import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.ConfiguredRepositories;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignMember;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import java.time.Clock;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class StartCampaignCommandHandler extends DomainCommandHandler<StartCampaignCommand> {

    private final CampaignRepository campaigns;
    private final ConfiguredRepositories configured;
    private final Projects projects;
    private final Clock clock;

    public StartCampaignCommandHandler(CampaignRepository campaigns, ConfiguredRepositories configured, Projects projects, Clock clock) {
        this.campaigns = campaigns;
        this.configured = configured;
        this.projects = projects;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(StartCampaignCommand command) {
        return CampaignRefusedException.answer(() -> {
            var repositories = configured.all().stream()
                    .collect(Collectors.toMap(CampaignMember::name, CampaignMember::delivers));
            return campaigns.locked(() -> {
                var campaign =
                        campaigns.find(command.campaign()).orElseThrow(CampaignRefusedException::unknown);
                campaign.requireRevision(command.revision());
                var targets = campaign.repositories().stream().filter(CampaignMember::target).toList();
                var gone = targets.stream()
                        .map(CampaignMember::name)
                        .filter(name -> !repositories.getOrDefault(name, false))
                        .toList();
                if (!gone.isEmpty()) {
                    throw CampaignRefusedException.conflict(
                            "These repositories are no longer configured or no longer deliver pull requests: "
                                    + String.join(", ", gone));
                }
                var iterating = targets.stream()
                        .map(target -> projects.ofRepository(target.name()))
                        .filter(project -> project.iterations() != null && project.iterations().required())
                        .map(ProjectView::key)
                        .distinct()
                        .sorted()
                        .toList();
                if (campaign.urgentReason() == null && !iterating.isEmpty()) {
                    throw CampaignRefusedException.invalid(
                            "Say why the change cannot wait for the next iteration of: " + String.join(", ", iterating));
                }
                campaign.start(command.actor(), clock.instant());
                campaigns.save(campaign);
                return campaign.id();
            });
        });
    }
}
