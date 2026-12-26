package dev.asf.agentexecution.core;

/** Why a replay was not requested or not stopped. */
public sealed interface ReplayRejection {

    record NotFound() implements ReplayRejection {}

    record Refused(String reason) implements ReplayRejection {}
}
