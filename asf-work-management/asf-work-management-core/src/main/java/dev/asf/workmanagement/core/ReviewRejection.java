package dev.asf.workmanagement.core;

/** Why the review of a pull request was not accepted. {@code reason} says it for the person who asked. */
public sealed interface ReviewRejection {

    /** The request names a repository or a pull request that there is none of. */
    record Invalid(String reason) implements ReviewRejection {}

    /** The pull request cannot be reviewed, or reviews are not available. */
    record Refused(String reason) implements ReviewRejection {}

    /** The platform does not answer: asking again may help. */
    record Unavailable() implements ReviewRejection {}
}
