package dev.asf.governance.core.domain.model;

/** What people decide about at a gate. It follows from what the run of the gate produced, not from a definition. */
public enum GateSubject {
    /** The code that would be delivered. Its requester never decides about it. */
    CHANGE,
    /** What the work is meant to be, before code is written. Only its requester decides about it. */
    SPECIFICATION,
    /** An action on production that a runbook names. Its digest is that of the action with its inputs. */
    ACTION
}
