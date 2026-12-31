package dev.asf.workmanagement.core.application.advancecampaigns;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.BriefRule;
import dev.asf.workmanagement.core.CampaignProgress;
import dev.asf.workmanagement.core.CampaignRefusedException;
import dev.asf.workmanagement.core.CampaignStates;
import dev.asf.workmanagement.core.ConfiguredRepositories;
import dev.asf.workmanagement.core.IntentText;
import dev.asf.workmanagement.core.TargetState;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignLink;
import dev.asf.workmanagement.core.domain.model.CampaignMember;
import dev.asf.workmanagement.core.domain.model.CampaignStatus;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Moves campaigns on, from the states of their work alone: ends one whose targets have all ended, stops one whose
 * failures or cost exceed its limits, and starts the work that the limits leave room for. All in the lock of campaigns,
 * as the limit of a project counts the work of all of them. Repeating it creates nothing twice: the ID of a work item
 * follows from campaign and repository.
 */
public class AdvanceCampaignsCommandHandler extends DomainCommandHandler<AdvanceCampaignsCommand> {

    /** The channel of the intents of campaigns. */
    public static final String CHANNEL = "campaign";

    private final CampaignRepository campaigns;
    private final CampaignStates states;
    private final WorkItemRepository workItems;
    private final Projects projects;
    private final ConfiguredRepositories configured;
    private final BriefRule briefRule;
    private final Clock clock;

    public AdvanceCampaignsCommandHandler(
            CampaignRepository campaigns,
            CampaignStates states,
            WorkItemRepository workItems,
            Projects projects,
            ConfiguredRepositories configured,
            BriefRule briefRule,
            Clock clock) {
        this.campaigns = campaigns;
        this.states = states;
        this.workItems = workItems;
        this.projects = projects;
        this.configured = configured;
        this.briefRule = briefRule;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(AdvanceCampaignsCommand command) {
        if (campaigns.findAll().stream().noneMatch(AdvanceCampaignsCommandHandler::moves)) {
            return DomainCommandResponse.successResponse(0);
        }
        // Outside the lock: the execution service may take its time.
        var repositories = repositories();
        return DomainCommandResponse.successResponse(campaigns.locked(() -> {
            var all = campaigns.findAll().reversed();
            int started = 0;
            for (var campaign : all) {
                if (moves(campaign)) {
                    started += advance(campaign, all, repositories);
                }
            }
            return started;
        }));
    }

    private static boolean moves(Campaign campaign) {
        return campaign.status() == CampaignStatus.RUNNING || campaign.status() == CampaignStatus.STOPPED;
    }

    /** Which configured repositories deliver, or null while that cannot be asked. */
    private Map<String, Boolean> repositories() {
        try {
            var found = new HashMap<String, Boolean>();
            configured.all().forEach(member -> found.put(member.name(), member.delivers()));
            return found;
        } catch (CampaignRefusedException e) {
            return null;
        }
    }

    private int advance(Campaign campaign, List<Campaign> all, Map<String, Boolean> repositories) {
        var reads = states.read(campaign);
        var changed = false;
        // A target that goes on is no longer the failure that a person accepted.
        for (var read : reads) {
            if (read.member().excused() && !read.target().state().failed()) {
                campaign.record(read.member().excuse(false));
                changed = true;
            }
        }
        var targets = CampaignStates.targets(reads);
        if (CampaignProgress.allEnded(targets)) {
            campaign.done();
            campaigns.save(campaign);
            return 0;
        }
        if (campaign.status() != CampaignStatus.RUNNING) {
            if (changed) {
                campaigns.save(campaign);
            }
            return 0;
        }
        var cost = states.cost(campaign).usd();
        var cause = CampaignProgress.stops(targets, campaign.limits(), cost, campaign.budgetUsd());
        if (cause != null) {
            var failures = CampaignProgress.failures(targets);
            campaign.stop(cause, null, null, new Campaign.Figures(failures.failed(), failures.ended(), cost));
            campaigns.save(campaign);
            return 0;
        }
        int started = 0;
        if (repositories != null) {
            var cannotStart = new HashSet<String>();
            for (var read : reads) {
                if (read.target().state() != TargetState.WAITING) {
                    continue;
                }
                var member = campaign.repository(read.member().name());
                var reason = obstacle(campaign, member.name(), repositories);
                if (reason != null) {
                    cannotStart.add(member.name());
                }
                if (!Objects.equals(reason, member.waitingReason())) {
                    campaign.record(member.waiting(reason));
                    changed = true;
                }
            }
            var due = CampaignProgress.startable(
                    targets, campaign.limits(), states.openElsewhere(all, campaign.id()), cannotStart);
            for (var target : due) {
                start(campaign, campaign.repository(target.repository()));
                started++;
            }
        }
        if (changed || started > 0) {
            campaigns.save(campaign);
        }
        return started;
    }

    private String obstacle(Campaign campaign, String repository, Map<String, Boolean> repositories) {
        var delivers = repositories.get(repository);
        if (delivers == null) {
            return "It is no longer configured";
        }
        if (!delivers) {
            return "It no longer delivers pull requests";
        }
        var project = projects.ofRepository(repository);
        return requiresIterations(project) && campaign.urgentReason() == null
                ? "The project " + project.key() + " now requires iterations, and the campaign gives no reason"
                : null;
    }

    private static boolean requiresIterations(ProjectView project) {
        return project.iterations() != null && project.iterations().required();
    }

    private void start(Campaign campaign, CampaignMember member) {
        var name = "campaign/%s/%s".formatted(campaign.id(), member.name());
        var id = new WorkItemId(id(name + "/work-item"));
        if (workItems.find(id).isEmpty()) {
            var project = projects.ofRepository(member.name());
            var intent = Intent.ofCampaign(
                    id(name + "/intent"),
                    CHANNEL,
                    campaign.startedBy(),
                    member.name(),
                    IntentText.ofCampaign(campaign.brief(), member.search().matches()),
                    clock.instant(),
                    requiresIterations(project) ? campaign.urgentReason() : null);
            workItems.create(
                    intent,
                    WorkItem.createForCampaign(
                            id,
                            intent,
                            project.key(),
                            project.workflow(),
                            new CampaignLink(campaign.id(), briefRule.fromBrief(project))));
        }
        campaign.record(member.started(id));
    }

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }
}
