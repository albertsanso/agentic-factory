package dev.asf.workmanagement.core.domain.model;

/** Follows from the work of a requirement and from what covers its criteria. Nobody sets it. */
public enum RequirementStatus {
    OPEN,
    /** In the scope of an iteration that has not started. */
    PLANNED,
    IN_PROGRESS,
    /** Some work is done and none runs, and at least one criterion is open. */
    PARTIALLY_DELIVERED,
    DELIVERED,
    /** Delivered, and all its work that was not cancelled is in production. A later rollback does not change it. */
    DEPLOYED;

    /** Whether nothing of it is left to do. */
    public boolean delivered() {
        return this == DELIVERED || this == DEPLOYED;
    }
}
