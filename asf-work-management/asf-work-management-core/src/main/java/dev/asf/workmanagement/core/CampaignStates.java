package dev.asf.workmanagement.core;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.DeliveryStatus;
import dev.asf.changedelivery.api.PullRequestView;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignMember;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads where the targets of campaigns stand from their work items and pull requests, and what their work cost. The
 * state is never copied into the campaign.
 */
public class CampaignStates {

    private final WorkItemRepository workItems;
    private final ChangeDeliveryApi delivery;
    private final Projects projects;
    private final RunCosts costs;

    public CampaignStates(
            WorkItemRepository workItems, ChangeDeliveryApi delivery, Projects projects, RunCosts costs) {
        this.workItems = workItems;
        this.delivery = delivery;
        this.projects = projects;
        this.costs = costs;
    }

    /** One chosen repository with its work; {@code workItem} and {@code pullRequest} are null if there is none. */
    public record Read(
            CampaignMember member,
            CampaignProgress.Target target,
            WorkItem workItem,
            PullRequestView pullRequest) {}

    /** The chosen repositories, left out ones included. */
    public List<Read> read(Campaign campaign) {
        return campaign.repositories().stream()
                .filter(CampaignMember::chosen)
                .map(member -> read(member))
                .toList();
    }

    public static List<CampaignProgress.Target> targets(List<Read> reads) {
        return reads.stream().map(Read::target).toList();
    }

    private Read read(CampaignMember member) {
        var workItem = member.workItem() == null ? null : workItems.find(member.workItem()).orElse(null);
        var pullRequest = workItem == null
                ? null
                : delivery.find(workItem.id()).orElse(null);
        var state = member.leftOut()
                ? TargetState.LEFT_OUT
                : workItem == null ? TargetState.WAITING : state(workItem, pullRequest);
        var project = workItem == null ? projects.ofRepository(member.name()).key() : workItem.project();
        return new Read(
                member,
                new CampaignProgress.Target(
                        member.name(),
                        project,
                        member.pilot(),
                        member.excused(),
                        state,
                        pullRequest != null && pullRequest.status() == DeliveryStatus.OPEN),
                workItem,
                pullRequest);
    }

    private static TargetState state(WorkItem workItem, PullRequestView pullRequest) {
        return switch (workItem.status()) {
            case BLOCKED -> TargetState.BLOCKED;
            case CANCELLED -> TargetState.CANCELLED;
            case DONE -> pullRequest != null && pullRequest.status() == DeliveryStatus.MERGED
                    ? TargetState.MERGED
                    : TargetState.NO_CHANGE;
            case IN_REVIEW -> TargetState.IN_REVIEW;
            case RECEIVED, IN_PROGRESS, AWAITING_APPROVAL, PAUSED, DELIVERING -> workItem.inReview()
                    ? TargetState.IN_REVIEW
                    : TargetState.IN_PROGRESS;
        };
    }

    /** The known cost of a campaign, and whether that is all of it. */
    public record Cost(BigDecimal usd, boolean complete) {}

    public Cost cost(Campaign campaign) {
        List<WorkItemId> ids = campaign.repositories().stream()
                .map(CampaignMember::workItem)
                .filter(Objects::nonNull)
                .toList();
        var found = ids.isEmpty() ? Map.<WorkItemId, RunCosts.Cost>of() : costs.ofWorkItems(ids);
        return new Cost(
                found.values().stream().map(RunCosts.Cost::costUsd).reduce(BigDecimal.ZERO, BigDecimal::add),
                found.values().stream().allMatch(RunCosts.Cost::complete));
    }

    /** The open work of all campaigns but {@code campaign}, by project; also that of ended ones. */
    public Map<String, Integer> openElsewhere(List<Campaign> all, UUID campaign) {
        var open = new HashMap<String, Integer>();
        for (var other : all) {
            if (other.id().equals(campaign)) {
                continue;
            }
            for (var read : read(other)) {
                // Left out repositories have no work, and what has ended takes no place.
                if (read.target().open()) {
                    open.merge(read.target().project(), 1, Integer::sum);
                }
            }
        }
        return open;
    }

    static Optional<Read> of(List<Read> reads, String repository) {
        return reads.stream().filter(read -> read.member().name().equals(repository)).findFirst();
    }
}
