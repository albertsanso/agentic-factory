package dev.asf.workmanagement.core.domain.model;

/** Where a work item got blocked. The reason itself is free text, partly written by agents. */
public enum BlockCause {
    /** A stage failed or used up its rework rounds. */
    STAGE,
    DELIVERY,
    /** The checks of its pull request still fail after the rework rounds. */
    CHECKS
}
