package dev.asf.workmanagement.core.domain.model;

import java.util.Objects;

/**
 * What a person said to a work item, which every later run receives. An {@link Kind#ANSWER} answers the reason
 * {@code question} for which it was blocked in {@code stage}; a {@link Kind#REQUESTED_CHANGE} is what a reviewer
 * asked to change at the gate after {@code stage}, and has an empty question.
 */
public record Clarification(String stage, String question, String answer, Kind kind) {

    public enum Kind {
        ANSWER,
        REQUESTED_CHANGE,
        /** Changes requested in a review of the pull request: the words of a person. */
        REVIEW,
        /** Failed checks of the pull request: output of a machine. */
        CHECKS,
        /** Files that conflict with the base branch. */
        CONFLICT
    }

    public Clarification {
        Objects.requireNonNull(stage, "stage must not be null");
        Objects.requireNonNull(question, "question must not be null");
        Objects.requireNonNull(kind, "kind must not be null");
        if (answer == null || answer.isBlank()) {
            throw new IllegalArgumentException("answer must not be blank");
        }
    }

    public Clarification(String stage, String question, String answer) {
        this(stage, question, answer, Kind.ANSWER);
    }

    public static Clarification requestedChange(String stage, String comment) {
        return new Clarification(stage, "", comment, Kind.REQUESTED_CHANGE);
    }

    /** Feedback from the pull request of the change that the run of {@code stage} produced. */
    public static Clarification feedback(String stage, Kind kind, String text) {
        return new Clarification(stage, "", text, kind);
    }
}
