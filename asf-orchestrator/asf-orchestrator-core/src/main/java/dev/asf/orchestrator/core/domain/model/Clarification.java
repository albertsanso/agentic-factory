package dev.asf.orchestrator.core.domain.model;

/**
 * What a person said about a work item: an {@code answer} to a block with {@code reason}, or, if
 * {@code requestedChange}, what a reviewer asked to change, without a reason.
 */
public record Clarification(String reason, String answer, boolean requestedChange) {

    public Clarification(String reason, String answer) {
        this(reason, answer, false);
    }

    public static Clarification requestedChange(String comment) {
        return new Clarification("", comment, true);
    }
}
