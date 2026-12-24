package dev.asf.workmanagement.core.domain.model;

public enum TaskState {
    /** For the changes of other tasks, for a free place, or for the end of a pause. */
    WAITING,
    RUNNING,
    /** Its changes are being merged, wait for that, or wait for an agent that resolves their conflict. */
    MERGING,
    BLOCKED,
    /** Its changes are part of the change of the work item. */
    DONE
}
