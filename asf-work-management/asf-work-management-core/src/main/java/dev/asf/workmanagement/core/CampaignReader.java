package dev.asf.workmanagement.core;

import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignMember;
import java.util.List;
import java.util.TreeSet;

/** Puts together what people read about a campaign. */
public class CampaignReader {

    private final CampaignStates states;
    private final Projects projects;
    private final BriefRule briefRule;

    public CampaignReader(CampaignStates states, Projects projects, BriefRule briefRule) {
        this.states = states;
        this.projects = projects;
        this.briefRule = briefRule;
    }

    public CampaignSummary summary(Campaign campaign) {
        return summary(campaign, states.read(campaign));
    }

    private static CampaignSummary summary(Campaign campaign, List<CampaignStates.Read> reads) {
        int done = 0;
        int open = 0;
        int failed = 0;
        int waiting = 0;
        for (var read : reads) {
            switch (read.target().state()) {
                case MERGED, NO_CHANGE -> done++;
                case IN_PROGRESS, IN_REVIEW -> open++;
                case BLOCKED, CANCELLED -> failed++;
                case WAITING -> waiting++;
                case LEFT_OUT -> {}
            }
        }
        return new CampaignSummary(
                campaign.id(),
                campaign.brief().title(),
                campaign.status(),
                campaign.stopCause(),
                campaign.createdAt(),
                done,
                open,
                failed,
                waiting);
    }

    public CampaignDetails details(Campaign campaign) {
        var reads = states.read(campaign);
        var targets = CampaignStates.targets(reads);
        var failures = CampaignProgress.failures(targets);
        var cost = states.cost(campaign);
        var urgent = new TreeSet<String>();
        var repositories = campaign.repositories().stream()
                .map(member -> repository(member, reads, urgent))
                .toList();
        return new CampaignDetails(
                summary(campaign, reads),
                campaign.brief(),
                campaign.criterion(),
                campaign.limits(),
                campaign.budgetUsd(),
                campaign.urgentReason(),
                campaign.revision(),
                campaign.createdBy(),
                campaign.startedBy(),
                campaign.startedAt(),
                campaign.stopCause(),
                campaign.stopReason(),
                cost.usd(),
                cost.complete(),
                failures.failed(),
                failures.ended(),
                CampaignProgress.pilotOver(targets),
                List.copyOf(urgent),
                repositories);
    }

    private CampaignDetails.Repository repository(
            CampaignMember member, List<CampaignStates.Read> reads, TreeSet<String> urgent) {
        var read = CampaignStates.of(reads, member.name()).orElse(null);
        var workItem = read == null ? null : read.workItem();
        ProjectView project = projects.ofRepository(member.name());
        var key = workItem == null ? project.key() : workItem.project();
        if (member.target() && project.iterations() != null && project.iterations().required()) {
            urgent.add(project.key());
        }
        var ownSpecification = workItem != null
                ? workItem.campaign() != null && !workItem.campaign().fromBrief()
                : member.target() && !briefRule.fromBrief(project);
        var search = member.search();
        var pullRequest = read == null ? null : read.pullRequest();
        return new CampaignDetails.Repository(
                member.name(),
                member.delivers(),
                key,
                search.state(),
                search.reason(),
                search.matches(),
                search.more(),
                search.vulnerabilityData(),
                member.chosen(),
                member.pilot(),
                member.byHand(),
                member.excused(),
                read == null ? null : read.target().state(),
                ownSpecification,
                member.workItem(),
                member.waitingReason(),
                workItem == null ? null : workItem.blockedReason(),
                pullRequest == null ? null : pullRequest.number(),
                pullRequest == null ? null : pullRequest.url());
    }
}
