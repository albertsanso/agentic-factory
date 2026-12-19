package dev.asf.agentexecution.api;

/** The token does not belong to the claim that was named: it is unknown, ended, or of another attempt. */
public class RunNotHeldException extends RuntimeException {

    public RunNotHeldException(String message) {
        super(message);
    }
}
