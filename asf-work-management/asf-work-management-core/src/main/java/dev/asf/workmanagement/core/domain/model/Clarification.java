package dev.asf.workmanagement.core.domain.model;

import java.util.Objects;

/**
 * What a person said to a blocked work item. {@code question} is the reason it was blocked for in
 * {@code stage}.
 */
public record Clarification(String stage, String question, String answer) {

    public Clarification {
        Objects.requireNonNull(stage, "stage must not be null");
        Objects.requireNonNull(question, "question must not be null");
        if (answer == null || answer.isBlank()) {
            throw new IllegalArgumentException("answer must not be blank");
        }
    }
}
