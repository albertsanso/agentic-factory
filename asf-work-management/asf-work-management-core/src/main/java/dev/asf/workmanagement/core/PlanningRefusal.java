package dev.asf.workmanagement.core;

/**
 * Why something about requirements or iterations was not done. {@code subject} is what the message is about, such as
 * the ID of a criterion, or null.
 */
public record PlanningRefusal(Reason reason, String message, String subject) {

    public enum Reason {
        INVALID,
        /** There is no such project, requirement or iteration, or the caller has no access to it. */
        UNKNOWN,
        /** The state does not allow it, or it was changed since the caller read it. */
        CONFLICT,
        /** The caller has not the role that it needs. */
        FORBIDDEN,
        /** Something that must be asked cannot be asked at the moment. */
        UNAVAILABLE
    }
}
