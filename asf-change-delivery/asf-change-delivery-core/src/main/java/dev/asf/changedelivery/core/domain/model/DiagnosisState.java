package dev.asf.changedelivery.core.domain.model;

public enum DiagnosisState {
    /** The build still has to be looked at. */
    REQUESTED,
    /** Its failed jobs run again. */
    REPEATING,
    /** The agent has what it needs. */
    PREPARED,
    POSTED,
    FAILED,
    WITHDRAWN;

    /** Whether the diagnosis is over. */
    public boolean ended() {
        return this == POSTED || this == WITHDRAWN;
    }
}
