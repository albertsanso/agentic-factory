package dev.asf.changedelivery.core.domain.model;

public enum ChangeSetStatus {
    REQUESTED,
    OPEN,
    /** Feedback sent the work back, or an update of the open pull request was requested. */
    REVISING,
    FAILED,
    WITHDRAWN,
    EMPTY,
    MERGED,
    CLOSED
}
