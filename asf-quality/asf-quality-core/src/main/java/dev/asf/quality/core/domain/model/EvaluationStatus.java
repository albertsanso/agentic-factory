package dev.asf.quality.core.domain.model;

public enum EvaluationStatus {
    RUNNING,
    /** Every trial passed or failed. */
    COMPLETE,
    /** The limit was reached, it was stopped, or a trial could not be graded. */
    INCOMPLETE
}
