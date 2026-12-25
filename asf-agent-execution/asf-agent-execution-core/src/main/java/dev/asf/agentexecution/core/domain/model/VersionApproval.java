package dev.asf.agentexecution.core.domain.model;

/** Whether a second person has to agree before a version gets any run. The last two are final. */
public enum VersionApproval {
    /** From a folder, or without a tool that is new to its role. */
    NOT_NEEDED,
    WAITING,
    APPROVED,
    DECLINED;

    /** Whether runs may use such a version, those of evaluations included. */
    public boolean usable() {
        return this == NOT_NEEDED || this == APPROVED;
    }
}
