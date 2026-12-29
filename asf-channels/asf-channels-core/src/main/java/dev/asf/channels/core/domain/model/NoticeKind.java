package dev.asf.channels.core.domain.model;

/** What people should know. */
public enum NoticeKind {
    /** A gate waits for people. */
    GATE,
    /** Work is blocked. */
    BLOCKED,
    /** A budget is used up. */
    BUDGET,
    /** The work of a requester has a result. */
    RESULT,
    /** A watched branch is broken, and its diagnosis is posted. */
    BROKEN_BRANCH
}
