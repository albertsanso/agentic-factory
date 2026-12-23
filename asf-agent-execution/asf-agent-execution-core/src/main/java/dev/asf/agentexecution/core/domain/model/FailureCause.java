package dev.asf.agentexecution.core.domain.model;

/** Whose failure a failed run is: the agent's, or that of what it runs on. */
public enum FailureCause {
    AGENT,
    FACTORY
}
