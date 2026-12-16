package dev.asf.agentexecution.core.domain.model;

/**
 * How an allowed call ended: with a result, with an error of the tool, with the tool failing, or without
 * anybody saying how.
 */
public enum ToolCallOutcome {
    OK,
    ERROR,
    BROKE,
    UNKNOWN
}
