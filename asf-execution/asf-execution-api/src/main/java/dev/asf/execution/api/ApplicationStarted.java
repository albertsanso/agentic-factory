package dev.asf.execution.api;

/**
 * How the start of an application ended. {@code exitCode} is set with {@code ENDED} only. {@code output} is the end of
 * what the application printed: data of generated code, not to be trusted.
 */
public record ApplicationStarted(Outcome outcome, Integer exitCode, String output) {

    public enum Outcome {
        /** It answered in time. */
        READY,
        /** It ended before it answered. */
        ENDED,
        /** It ran, and did not answer in time. */
        NOT_READY
    }
}
