package dev.asf.workmanagement.core.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * The campaign that a work item belongs to, set when it is created and never changed. With {@code fromBrief} the brief
 * of the campaign takes the place of its specification; without, its specification has to keep the criteria of the
 * brief.
 */
public record CampaignLink(UUID campaign, boolean fromBrief) {

    public CampaignLink {
        Objects.requireNonNull(campaign, "campaign must not be null");
    }
}
