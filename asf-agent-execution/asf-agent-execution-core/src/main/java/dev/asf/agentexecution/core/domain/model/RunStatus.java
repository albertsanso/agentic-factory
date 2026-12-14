package dev.asf.agentexecution.core.domain.model;

public enum RunStatus {
    QUEUED,
    RUNNING,
    SUCCEEDED,
    DEFECTS_FOUND,
    FAILED,
    CANCELLED
}
