package dev.asf.workmanagement.core.domain.model;

/** Follows from the work of a requirement and from what covers its criteria. Nobody sets it. */
public enum RequirementStatus {
    OPEN,
    /** In the scope of an iteration that has not started. */
    PLANNED,
    IN_PROGRESS,
    /** Some work is done and none runs, and at least one criterion is open. */
    PARTIALLY_DELIVERED,
    DELIVERED
}
