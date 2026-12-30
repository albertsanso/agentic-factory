package dev.asf.changedelivery.core.domain.model;

/** A release moves from a draft through its sign-off to tags; until a tag exists, it can be cancelled. */
public enum ReleaseState {
    DRAFT,
    IN_SIGN_OFF,
    SIGNED,
    RELEASED,
    CANCELLED;

    /** A project has at most one release that is open. */
    public boolean open() {
        return this == DRAFT || this == IN_SIGN_OFF;
    }

    /** Whether the next release starts where this one ends. */
    public boolean signed() {
        return this == SIGNED || this == RELEASED;
    }
}
