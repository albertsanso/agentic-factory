package dev.asf.projectworkflow.core;

/** Why something about a draft or a version from the portal was not done. */
public record WorkflowRefusal(Reason reason, String message) {

    public enum Reason {
        /** Something about what was entered. */
        INVALID,
        /** Somebody changed the draft after it was read. */
        OUTDATED,
        UNKNOWN,
        /** The new version has less control, and the person has not the approver role {@code security}. */
        NEEDS_SECURITY,
        /** The version is from a file, which decides about it. */
        FILE,
        /** The repositories cannot be asked for at the moment. */
        UNAVAILABLE
    }
}
