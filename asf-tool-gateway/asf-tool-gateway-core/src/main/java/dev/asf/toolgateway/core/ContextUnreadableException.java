package dev.asf.toolgateway.core;

/** The repository cannot be read for a context pack. The run goes on without one, and the reason is recorded. */
public class ContextUnreadableException extends RuntimeException {

    public ContextUnreadableException(String reason) {
        super(reason);
    }

    public ContextUnreadableException(String reason, Throwable cause) {
        super(reason, cause);
    }
}
