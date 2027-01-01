package dev.asf.workmanagement.core;

/** Why the label of an issue starts no work. */
public enum IssueRefusal {
    /** The user is unknown, may not submit intents to the project, or the intent would be refused. */
    NOT_ALLOWED,
    /** The project accepts intents only with a reason why they cannot wait for an iteration. */
    ITERATION_REQUIRED,
    /** The repositories cannot be read at the moment: asking again later may work. */
    UNAVAILABLE
}
