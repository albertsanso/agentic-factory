package dev.asf.agentexecution.core.domain.model;

/** What a run is for. Only one that does the work of a work item has one; for the others another ID takes its place. */
public enum RunPurpose {
    WORK,
    /** A trial of an evaluation of an agent version. */
    TRIAL,
    /** A proposal for the scope of an iteration. */
    PROPOSAL,
    /** A repetition of a run of a work item, which its result never reaches. */
    REPLAY
}
