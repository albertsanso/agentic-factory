package dev.asf.agentworker.core;

/** The tools or the sandbox behind them are gone. The run has to start over in another attempt. */
public class ToolsUnavailableException extends RuntimeException {

    public ToolsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
