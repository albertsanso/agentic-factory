package dev.asf.projectworkflow.core;

/** A definition or the set of definitions is wrong; the message names the file and, if one is, the stage. */
public class InvalidWorkflowException extends RuntimeException {

    public InvalidWorkflowException(String message) {
        super(message);
    }

    public InvalidWorkflowException(String message, Throwable cause) {
        super(message, cause);
    }
}
