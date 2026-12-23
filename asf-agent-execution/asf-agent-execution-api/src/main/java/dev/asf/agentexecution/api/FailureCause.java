package dev.asf.agentexecution.api;

/** Whose failure a failed run is: the agent's, or that of what it runs on. */
public enum FailureCause {
    /** The agent gave up, declined, broke its schema, or used up its calls or budget. */
    AGENT,
    /** The worker, the gateway, the model or the sandbox was not there for it. */
    FACTORY
}
