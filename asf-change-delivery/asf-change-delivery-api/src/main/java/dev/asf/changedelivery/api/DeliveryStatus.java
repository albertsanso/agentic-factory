package dev.asf.changedelivery.api;

public enum DeliveryStatus {
    REQUESTED,
    OPEN,
    FAILED,
    WITHDRAWN,
    /** The change was empty, so there is no pull request. */
    EMPTY,
    /** Feedback sent the work back, or an update of the open pull request is on its way. */
    REVISING,
    MERGED,
    CLOSED
}
