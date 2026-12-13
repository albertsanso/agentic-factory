package dev.asf.agentworker.core;

/**
 * The tools or the sandbox behind them cannot be reached. Before the agent starts, opening them is tried again and
 * the run keeps its attempt. After that, the work in the sandbox is lost and the run has to start over, which costs
 * an attempt.
 */
public class ToolsUnavailableException extends RuntimeException {

    public ToolsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
