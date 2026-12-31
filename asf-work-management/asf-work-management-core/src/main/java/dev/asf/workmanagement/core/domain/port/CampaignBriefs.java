package dev.asf.workmanagement.core.domain.port;

import dev.asf.workmanagement.core.domain.model.ApprovedBrief;
import java.util.Optional;
import java.util.UUID;

/** The briefs of campaigns. */
public interface CampaignBriefs {

    /** Empty while the campaign has not started. */
    Optional<ApprovedBrief> findApproved(UUID campaign);
}
