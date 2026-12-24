package dev.asf.workmanagement.core.domain.model;

public enum IterationStatus {
    PLANNED,
    /** Its scope waits for approval, or has it and waits to be started. */
    SUBMITTED,
    ACTIVE,
    /** Its time is over, or a person ended it: nothing more starts, and people decide about what is unfinished. */
    IN_REVIEW,
    CLOSED
}
