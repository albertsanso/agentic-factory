package dev.asf.workmanagement.core.application.storecampaignsearch;

import dev.asf.workmanagement.core.domain.model.CampaignStatus;
import dev.asf.workmanagement.core.domain.model.RepositorySearchState;
import dev.asf.workmanagement.core.domain.model.SearchState;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Stores what a search answered, unless it is of an earlier criterion or of a claim that was lost. A search that may
 * answer later waits {@code retryDelay} for its next attempt.
 */
public class StoreCampaignSearchCommandHandler extends DomainCommandHandler<StoreCampaignSearchCommand> {

    private final CampaignRepository campaigns;
    private final Duration retryDelay;
    private final int maxAttempts;
    private final Clock clock;

    public StoreCampaignSearchCommandHandler(
            CampaignRepository campaigns, Duration retryDelay, int maxAttempts, Clock clock) {
        this.campaigns = campaigns;
        this.retryDelay = retryDelay;
        this.maxAttempts = maxAttempts;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(StoreCampaignSearchCommand command) {
        return DomainCommandResponse.successResponse(campaigns.locked(() -> {
            var campaign = campaigns.find(command.campaign()).orElse(null);
            if (campaign == null
                    || campaign.status() != CampaignStatus.PREPARING
                    || campaign.criterionRevision() != command.criterionRevision()) {
                return false;
            }
            var member = campaign.repository(command.repository());
            if (member == null
                    || member.search().state() != SearchState.WAITING
                    || member.search().attempts() != command.attempt()) {
                return false;
            }
            var answer = command.answer();
            campaign.record(member.searched(answer.retryable() && command.attempt() < maxAttempts
                    ? new RepositorySearchState(
                            SearchState.WAITING,
                            answer.reason(),
                            List.of(),
                            false,
                            null,
                            command.attempt(),
                            clock.instant().plus(retryDelay))
                    : new RepositorySearchState(
                            answer.state(),
                            answer.reason(),
                            answer.matches(),
                            answer.more(),
                            answer.vulnerabilityData(),
                            command.attempt(),
                            null)));
            campaigns.save(campaign);
            return true;
        }));
    }
}
