package dev.asf.workmanagement.core;

/** What a person can do with an iteration now, besides deciding for a role. */
public enum IterationAction {
    CHANGE,
    /** Ask an agent to propose the scope. */
    PROPOSE,
    SUBMIT,
    START,
    /** Change the scope while it is active. */
    CHANGE_SCOPE,
    END,
    CLOSE
}
