package dev.asf.execution.core.domain.model;

/** How a start ended, with the end of the output; {@code exitCode} is set with {@code ENDED} only. */
public record StartedApplication(Outcome outcome, Integer exitCode, String output) {

    public enum Outcome {
        READY,
        ENDED,
        NOT_READY
    }
}
