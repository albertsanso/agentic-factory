package dev.asf.agentexecution.core;

/** Why a request about canaries was refused. */
public sealed interface CanaryRejection {

    /** The request itself is wrong. */
    record Invalid(String reason) implements CanaryRejection {}

    /** It cannot be done as things are. */
    record Refused(String reason) implements CanaryRejection {}

    record NotFound() implements CanaryRejection {}

    /** The configured repositories cannot be asked for. */
    record Unavailable() implements CanaryRejection {}
}
