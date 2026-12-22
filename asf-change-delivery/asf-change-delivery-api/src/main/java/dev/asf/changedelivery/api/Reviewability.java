package dev.asf.changedelivery.api;

/** Whether a pull request can be reviewed. */
public sealed interface Reviewability {

    /** {@code url} is the address of the pull request. */
    record Reviewable(String url) implements Reviewability {}

    /** {@code reason} says why, for the person who asked. */
    record Refused(Kind kind, String reason) implements Reviewability {}

    /** The platform did not answer: asking again may help. */
    record Unavailable() implements Reviewability {}

    enum Kind {
        NOT_CONFIGURED,
        NOT_FOUND,
        NOT_OPEN,
        FORK,
        OF_THE_FACTORY,
        IN_PROGRESS
    }
}
