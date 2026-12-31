package dev.asf.workmanagement.core.application.claimcampaignsearch;

import dev.asf.workmanagement.core.SearchTask;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignMember;
import dev.asf.workmanagement.core.domain.model.CampaignStatus;
import dev.asf.workmanagement.core.domain.model.RepositorySearchState;
import dev.asf.workmanagement.core.domain.model.SearchState;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Takes one search for {@code lease}. A claim that nobody answers is lost, and after {@link #MAX_ATTEMPTS} the
 * repository is not known, so that the others go on.
 */
public class ClaimCampaignSearchCommandHandler extends DomainCommandHandler<ClaimCampaignSearchCommand> {

    public static final int MAX_ATTEMPTS = 3;

    private final CampaignRepository campaigns;
    private final Duration lease;
    private final Clock clock;

    public ClaimCampaignSearchCommandHandler(CampaignRepository campaigns, Duration lease, Clock clock) {
        this.campaigns = campaigns;
        this.lease = lease;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ClaimCampaignSearchCommand command) {
        return DomainCommandResponse.successResponse(campaigns.locked(this::claim));
    }

    private List<SearchTask> claim() {
        var now = clock.instant();
        for (var campaign : campaigns.findAll().reversed()) {
            if (campaign.status() != CampaignStatus.PREPARING) {
                continue;
            }
            for (var member : campaign.repositories()) {
                var search = member.search();
                if (search.state() != SearchState.WAITING
                        || search.claimedUntil() != null && search.claimedUntil().isAfter(now)) {
                    continue;
                }
                if (search.attempts() >= MAX_ATTEMPTS) {
                    campaign.record(member.searched(RepositorySearchState.unknown(
                            "The search did not answer in %d attempts".formatted(MAX_ATTEMPTS))));
                    campaigns.save(campaign);
                    continue;
                }
                var attempt = search.attempts() + 1;
                campaign.record(member.searched(new RepositorySearchState(
                        SearchState.WAITING, search.reason(), List.of(), false, null, attempt, now.plus(lease))));
                campaigns.save(campaign);
                return List.of(task(campaign, member, attempt));
            }
        }
        return List.of();
    }

    private static SearchTask task(Campaign campaign, CampaignMember member, int attempt) {
        var name = "campaign/%s/%s/%d".formatted(campaign.id(), member.name(), campaign.criterionRevision());
        return new SearchTask(
                campaign.id(),
                member.name(),
                campaign.criterionRevision(),
                attempt,
                UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)),
                campaign.criterion());
    }
}
