package dev.asf.workmanagement.core;

/** Where the work of a campaign in one repository stands, computed from its work item and never kept. */
public enum TargetState {
    WAITING,
    IN_PROGRESS,
    IN_REVIEW,
    MERGED,
    /** Done without a need for a change: no pull request was opened. */
    NO_CHANGE,
    BLOCKED,
    CANCELLED,
    LEFT_OUT;

    public boolean ended() {
        return this == MERGED || this == NO_CHANGE || this == CANCELLED;
    }

    public boolean failed() {
        return this == BLOCKED || this == CANCELLED;
    }
}
