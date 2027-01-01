package dev.asf.projectworkflow.core;

/**
 * What somebody entered about automatic merging. With {@code enabled} false the project loses it, whatever else is
 * said. Otherwise {@code highestTier} is needed, and a share that is left out is the whole.
 */
public record ProposedAutomaticMerge(Boolean enabled, Integer highestTier, Integer reviewShare) {

    public boolean off() {
        return Boolean.FALSE.equals(enabled);
    }
}
