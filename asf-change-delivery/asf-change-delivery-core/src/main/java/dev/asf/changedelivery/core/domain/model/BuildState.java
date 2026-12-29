package dev.asf.changedelivery.core.domain.model;

/**
 * What became of a failed build: its failed jobs are {@code REPEATING}, or it is {@code FLAKY}, as they passed for
 * the same commit, or {@code BROKEN}.
 */
public enum BuildState {
    REPEATING,
    FLAKY,
    BROKEN
}
