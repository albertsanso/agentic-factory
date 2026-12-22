package dev.asf.changedelivery.core.domain.model;

/** Where the review of a pull request is. It has ended when it is posted or withdrawn. */
public enum ReviewState {
    REQUESTED,
    IMPORTED,
    POSTED,
    FAILED,
    WITHDRAWN;

    public boolean ended() {
        return this == POSTED || this == WITHDRAWN;
    }
}
