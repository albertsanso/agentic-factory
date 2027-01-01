package dev.asf.projectworkflow.core.domain.model;

/**
 * That the factory merges the pull requests of a project by itself: changes up to {@code highestTier}, of which people
 * review the share {@code reviewShare}, in percent, afterwards.
 */
public record AutomaticMerge(int highestTier, int reviewShare) {

    /** Nothing above it ever merges without a person. */
    public static final int HIGHEST_TIER = 1;

    /** Everything is reviewed until somebody who may weaken a project says otherwise. */
    public static final int WHOLE_SHARE = 100;

    public AutomaticMerge {
        if (highestTier < 0 || highestTier > HIGHEST_TIER) {
            throw new IllegalArgumentException(
                    "A project can let changes up to tier 0 or tier %d merge without a person".formatted(HIGHEST_TIER));
        }
        if (reviewShare < 1 || reviewShare > WHOLE_SHARE) {
            throw new IllegalArgumentException("The share of merges that people review is from 1 to 100 per cent");
        }
    }

    @Override
    public String toString() {
        return "up to tier %d, %d %% reviewed".formatted(highestTier, reviewShare);
    }
}
