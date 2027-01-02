package dev.asf.operations.core;

/** The request was sent and no answer says what became of it. */
public class WorkflowOutcomeUnknown extends RuntimeException {

    public WorkflowOutcomeUnknown(String message, Throwable cause) {
        super(message, cause);
    }
}
