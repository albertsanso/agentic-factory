package dev.asf.agentexecution.core.domain.model;

public enum TaskMergeStatus {
    /** Waits to be done, or is being done. */
    PENDING,
    MERGED,
    CONFLICT,
    FAILED,
    WITHDRAWN
}
