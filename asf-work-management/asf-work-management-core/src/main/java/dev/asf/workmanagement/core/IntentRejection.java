package dev.asf.workmanagement.core;

/** Why an intent was not accepted, or why the repositories could not be listed. */
public sealed interface IntentRejection {

    record UnknownRepository(String repository) implements IntentRejection {}

    /** The configured repositories cannot be asked for at the moment. */
    record RepositoriesUnavailable() implements IntentRejection {}
}
