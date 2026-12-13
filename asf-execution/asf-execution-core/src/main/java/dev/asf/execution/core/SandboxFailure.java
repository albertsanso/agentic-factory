package dev.asf.execution.core;

public class SandboxFailure extends RuntimeException {

    public enum Reason {
        /** The request can never succeed. */
        REJECTED,
        /** The sandbox does not exist, or not any more. */
        LOST,
        /** Temporary trouble; the same request may succeed later. */
        UNAVAILABLE
    }

    private final Reason reason;

    public SandboxFailure(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public SandboxFailure(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
