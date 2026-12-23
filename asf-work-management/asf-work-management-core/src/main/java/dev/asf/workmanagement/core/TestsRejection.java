package dev.asf.workmanagement.core;

/** Why a request for tests was not accepted. {@code reason} says it for the person who asked. */
public sealed interface TestsRejection {

    /** The request names no repository there is, or a path that is not inside a repository. */
    record Invalid(String reason) implements TestsRejection {}

    /** The factory cannot serve such a request for this repository as it is configured. */
    record Refused(String reason) implements TestsRejection {}

    /** The configured repositories cannot be asked for: asking again may help. */
    record Unavailable() implements TestsRejection {}
}
