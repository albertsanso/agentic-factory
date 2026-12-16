package dev.asf.workmanagement.core.domain.model;

/** Why a round of rework started. */
public enum ReworkCause {
    DEFECTS,
    /** A person asked for changes at a gate. */
    REQUESTED_CHANGES,
    REVIEW,
    CHECKS,
    CONFLICT
}
