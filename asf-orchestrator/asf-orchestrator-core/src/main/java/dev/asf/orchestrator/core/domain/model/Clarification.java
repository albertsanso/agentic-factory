package dev.asf.orchestrator.core.domain.model;

/**
 * What was said to a work item, with the {@code reason} of the block that it answers, if it is an
 * {@link Kind#ANSWER}. The other kinds have no reason: what a reviewer asked to change at a gate, and what the pull
 * request sent back: a review (the words of a person), failed checks (output of a machine) and a conflict.
 */
public record Clarification(String reason, String answer, Kind kind) {

    public enum Kind {
        ANSWER,
        REQUESTED_CHANGE,
        REVIEW,
        CHECKS,
        CONFLICT
    }

    public Clarification(String reason, String answer) {
        this(reason, answer, Kind.ANSWER);
    }

    public static Clarification requestedChange(String comment) {
        return new Clarification("", comment, Kind.REQUESTED_CHANGE);
    }

    public static Clarification of(Kind kind, String text) {
        return new Clarification("", text, kind);
    }
}
