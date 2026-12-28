package dev.asf.channels.core.domain.model;

/** How the work of a requester turned out. */
public enum WorkResult {
    PULL_REQUEST_OPENED,
    DONE,
    PULL_REQUEST_CLOSED,
    /** By somebody other than the requester. */
    CANCELLED
}
