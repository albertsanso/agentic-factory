package dev.asf.governance.core.domain.model;

/** What became of a merge without a person: not drawn for review, or drawn and waiting or decided. */
public enum MergeSampleState {
    NOT_DRAWN,
    WAITING,
    PASSED,
    DEFECT
}
