package dev.asf.agentexecution.core.domain.model;

/** Whether an external tool is offered, and if not, why. */
public enum ExternalToolState {
    /** Seen, and nobody approved it. */
    WAITING,
    /** The approved definition is the one that the server gives. */
    OFFERED,
    /** The server gives another definition than the approved one. */
    CHANGED,
    /** A person withdrew the approval, and nobody approved it since. */
    WITHDRAWN
}
