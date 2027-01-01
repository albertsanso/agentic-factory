package dev.asf.governance.api;

/** What became of the review of a change that was merged without a person. */
public enum MergeReview {
    NOT_DRAWN,
    WAITING,
    PASSED,
    DEFECT
}
