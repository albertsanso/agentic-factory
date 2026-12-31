package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.Brief;
import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import dev.asf.workmanagement.core.domain.model.CampaignStatus;
import dev.asf.workmanagement.core.domain.model.SearchCriterion;
import dev.asf.workmanagement.core.domain.model.SearchMatch;
import dev.asf.workmanagement.core.domain.model.SearchState;
import dev.asf.workmanagement.core.domain.model.StopCause;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * One campaign as people read it. {@code costUsd} is what is known to have been spent, and {@code costComplete} that
 * nothing is missing from it. {@code urgentProjects} are those of the chosen repositories that require iterations, so
 * that the campaign needs a reason.
 */
public record CampaignDetails(
        CampaignSummary summary,
        Brief brief,
        SearchCriterion criterion,
        CampaignLimits limits,
        BigDecimal budgetUsd,
        String urgentReason,
        long revision,
        String createdBy,
        String startedBy,
        Instant startedAt,
        StopCause stopCause,
        String stopReason,
        BigDecimal costUsd,
        boolean costComplete,
        int failedCounted,
        int endedCounted,
        boolean pilotOver,
        List<String> urgentProjects,
        List<Repository> repositories) {

    public CampaignDetails {
        urgentProjects = List.copyOf(urgentProjects);
        repositories = List.copyOf(repositories);
    }

    /**
     * {@code state} is null for a repository that is not chosen. {@code ownSpecification} says that work in it will
     * need, or needed, a specification that its requester approves.
     */
    public record Repository(
            String name,
            boolean delivers,
            String project,
            SearchState search,
            String searchReason,
            List<SearchMatch> matches,
            boolean more,
            String vulnerabilityData,
            boolean chosen,
            boolean pilot,
            boolean byHand,
            boolean excused,
            TargetState state,
            boolean ownSpecification,
            WorkItemId workItem,
            String waitingReason,
            String blockedReason,
            Integer pullRequestNumber,
            String pullRequestUrl) {}

    public CampaignStatus status() {
        return summary.status();
    }
}
