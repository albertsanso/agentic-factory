package dev.asf.changedelivery.api;

public enum DeliveryStatus {
    REQUESTED,
    OPEN,
    FAILED,
    WITHDRAWN,
    /** The change was empty, so there is no pull request. */
    EMPTY
}
