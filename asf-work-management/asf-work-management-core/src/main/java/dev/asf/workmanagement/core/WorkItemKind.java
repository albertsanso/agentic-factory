package dev.asf.workmanagement.core;

/** What a work item was asked for. */
public enum WorkItemKind {
    /** A change that an intent describes. */
    CHANGE,
    /** The review of a pull request that a person wrote. */
    REVIEW,
    DIAGNOSIS,
    /** Tests only. */
    TESTS
}
