package dev.asf.changedelivery.api;

/** Whether the failed build of a pull request can be diagnosed. */
public sealed interface Diagnosability {

    /** {@code url} is the address of the pull request and {@code commit} its head. */
    record Diagnosable(String url, String commit) implements Diagnosability {}

    /** {@code reason} says why, for the person who asked. */
    record Refused(Kind kind, String reason) implements Diagnosability {}

    /** The platform did not answer: asking again may help. */
    record Unavailable() implements Diagnosability {}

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
