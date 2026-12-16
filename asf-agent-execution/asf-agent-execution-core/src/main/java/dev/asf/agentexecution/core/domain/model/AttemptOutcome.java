package dev.asf.agentexecution.core.domain.model;

/** How one attempt of a run ended. */
public enum AttemptOutcome {
    SUCCEEDED,
    DEFECTS_FOUND,
    FAILED,
    /** Its worker stopped renewing the claim. */
    LEASE_LOST,
    CANCELLED
}
