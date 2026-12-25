package dev.asf.agentexecution.core.domain.model;

/**
 * When a canary counts as failed: from {@code minWorkItems} work items on, once more than {@code maxBlocked} percent of
 * them were blocked or more than {@code maxFailedRuns} percent of its runs failed.
 */
public record CanaryRules(int minWorkItems, int maxBlocked, int maxFailedRuns) {

    public CanaryRules {
        if (minWorkItems < 1) {
            throw new IllegalArgumentException("minWorkItems must be at least 1: " + minWorkItems);
        }
        requirePercentage("maxBlocked", maxBlocked);
        requirePercentage("maxFailedRuns", maxFailedRuns);
    }

    private static void requirePercentage(String name, int value) {
        if (value < 0 || value > 100) {
            throw new IllegalArgumentException(name + " must be a percentage from 0 to 100: " + value);
        }
    }
}
