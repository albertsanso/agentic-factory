package dev.asf.changedelivery.api;

/** What a pull request sent back to the agents. */
public enum FeedbackKind {
    /** A reviewer who may write to the repository requested changes. */
    REVIEW,
    /** Checks of the latest commit failed. */
    CHECKS,
    /** The change no longer merges into the base branch. */
    CONFLICT
}
