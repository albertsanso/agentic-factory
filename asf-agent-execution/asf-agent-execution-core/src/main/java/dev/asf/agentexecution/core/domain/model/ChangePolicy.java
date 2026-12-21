package dev.asf.agentexecution.core.domain.model;

/** What becomes of what the agent of a version does in its sandbox. */
public enum ChangePolicy {
    /** The changes are stored and the next stage starts from them. */
    COLLECT,
    /** Only the report is kept, so that the agent cannot change what it judges. */
    DISCARD
}
