package dev.asf.agentexecution.core;

import java.math.BigDecimal;
import java.util.List;

/**
 * A version that new work gets: the released one of its role ({@code RELEASED}), or the one of its running canary
 * ({@code CANARY}), which alone has {@code repositories}. {@code base} is the version that a person made it from, or null
 * for one from a folder.
 */
public record VersionInUse(
        String role,
        String version,
        String state,
        List<String> repositories,
        String model,
        String effort,
        List<String> tools,
        boolean keepsChanges,
        String base,
        VersionScore score,
        WorkCost cost) {

    /**
     * What the runs of the role cost per work item, of those requested in the last {@code days}. {@code averageUsd} is a
     * lower bound unless {@code complete}. It is null if {@code missing} says why: {@code NO_WORK} in that time, or
     * {@code NO_WORK_ITEMS} for a role that works without them.
     */
    public record WorkCost(int days, int workItems, BigDecimal averageUsd, boolean complete, String missing) {}
}
