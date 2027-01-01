package dev.asf.operations.core.domain.model;

/** {@code UNKNOWN} is never a success: the two sides could not be compared. */
public enum CheckState {
    PENDING,
    PASSED,
    REGRESSED,
    UNKNOWN,
    SUPERSEDED
}
