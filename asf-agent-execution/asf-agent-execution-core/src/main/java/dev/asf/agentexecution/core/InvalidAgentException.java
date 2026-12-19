package dev.asf.agentexecution.core;

/** A definition of an agent that cannot be published. The message names its folder. */
public class InvalidAgentException extends IllegalArgumentException {

    public InvalidAgentException(String message) {
        super(message);
    }
}
