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
    BROKEN_BRANCH,
    /** A release waits for its sign-off. It is about no work item. */
    RELEASE,
    /** A deployment made the telemetry worse. It has no work item. */
    REGRESSION,
    /** An agreed action on production that did not surely start, for those on call. */
    ACTION
}
