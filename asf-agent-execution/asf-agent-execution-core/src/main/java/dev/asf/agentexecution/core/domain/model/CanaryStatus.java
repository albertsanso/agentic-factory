package dev.asf.agentexecution.core.domain.model;

/** A canary runs until it ends in one of the other ways, for good. */
public enum CanaryStatus {
    RUNNING,
    /** A person released its version. */
    RELEASED,
    /** A person ended it. */
    WITHDRAWN,
    /** It exceeded a limit, and ended by itself. */
    FELL_BACK
}
