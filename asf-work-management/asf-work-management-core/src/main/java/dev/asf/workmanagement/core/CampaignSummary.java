package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.CampaignStatus;
import dev.asf.workmanagement.core.domain.model.StopCause;
import java.time.Instant;
import java.util.UUID;

/**
 * A campaign in a list, with the number of chosen repositories that are done, open, failed and waiting. Those left out
 * are in none of them.
 */
public record CampaignSummary(
        UUID id,
        String title,
        CampaignStatus status,
        StopCause stopCause,
        Instant createdAt,
        int done,
        int open,
        int failed,
        int waiting) {}
