package dev.asf.quality.core.domain.model;

public enum TrialStatus {
    /** Its run is not requested yet. */
    WAITING,
    /** Its run is queued or worked on. */
    RUNNING,
    /** Its run ended and the change waits to be graded. */
    ENDED,
    GRADING,
    PASSED,
    FAILED,
    /** The factory could not run or grade it: it does not count against the agent. */
    NOT_GRADED
}
