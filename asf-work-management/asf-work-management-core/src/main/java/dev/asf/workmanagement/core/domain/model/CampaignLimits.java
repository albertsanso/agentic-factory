package dev.asf.workmanagement.core.domain.model;

/**
 * How much of a campaign may be open at once and how much of it may fail.
 *
 * @param maxFailedPercent the share of failed repositories above which the campaign stops
 */
public record CampaignLimits(int maxOpenPerProject, int maxOpen, int maxFailedPercent) {

    public CampaignLimits {
        if (maxOpenPerProject < 1 || maxOpenPerProject > 1000 || maxOpen < 1 || maxOpen > 1000) {
            throw new IllegalArgumentException("A limit of open work is from 1 to 1000");
        }
        if (maxFailedPercent < 0 || maxFailedPercent > 100) {
            throw new IllegalArgumentException("The limit of failures is a percentage from 0 to 100");
        }
    }
}
