package dev.asf.issuetracking.core.domain.model;

public enum TrackedStatus {
    /** The label was accepted and the work has not started. */
    WAITING,
    STARTED,
    /** Nothing starts, and the issue says why. */
    REFUSED,
    /** The label was removed, the issue closed, or the label set again, before the work started. */
    WITHDRAWN,
    /** The work has ended, and the issue says so. */
    ENDED
}
