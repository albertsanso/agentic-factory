package dev.asf.changedelivery.core;

/** Whether the failed build of a pull request can be diagnosed. */
public sealed interface DiagnosabilityCheck {

    /** {@code url} is the address of the pull request and {@code commit} its head. */
    record Diagnosable(String url, String commit) implements DiagnosabilityCheck {}

    record Refused(Kind kind, String reason) implements DiagnosabilityCheck {}

    record Unavailable() implements DiagnosabilityCheck {}

    enum Kind {
        NOT_CONFIGURED,
        NOT_FOUND,
        NOT_OPEN,
        FORK,
        OF_THE_FACTORY,
        IN_PROGRESS,
        RUNNING,
        NOTHING_FAILED
    }
}
