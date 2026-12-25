package dev.asf.agentexecution.core.domain.model;

/** What ends a canary by itself: a figure above its limit. */
public enum CanaryLimit {
    BLOCKED_WORK_ITEMS,
    FAILED_RUNS,
    AVERAGE_COST
}
