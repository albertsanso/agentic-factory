package dev.asf.operations.core;

/** The platform did not start the workflow: nothing runs. */
public class WorkflowRefused extends RuntimeException {

    public WorkflowRefused(String message) {
        super(message);
    }
}
