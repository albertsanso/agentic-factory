package dev.asf.agentexecution.core;

/** What a worker reports at the end. */
public sealed interface RunOutcome {

    record Succeeded(String summary, String output) implements RunOutcome {}

    record Failed(String reason) implements RunOutcome {}
}
