package dev.asf.issuetracking.core.domain.model;

public enum RefusalReason {
    NOT_ALLOWED,
    ITERATION_REQUIRED,
    /** The issue changed after the label was set. */
    EDITED
}
