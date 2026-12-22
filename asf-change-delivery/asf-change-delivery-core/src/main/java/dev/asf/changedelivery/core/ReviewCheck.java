package dev.asf.changedelivery.core;

/** Whether a pull request can be reviewed. */
public sealed interface ReviewCheck {

    /** {@code url} is the address of the pull request. */
    record Reviewable(String url) implements ReviewCheck {}

    /** {@code reason} says why, for the person who asked. */
    record Refused(Kind kind, String reason) implements ReviewCheck {}

    /** The platform did not answer: asking again may help. */
    record Unavailable() implements ReviewCheck {}

    enum Kind {
        NOT_CONFIGURED,
        NOT_FOUND,
        NOT_OPEN,
        FORK,
        OF_THE_FACTORY,
        IN_PROGRESS
    }
}
