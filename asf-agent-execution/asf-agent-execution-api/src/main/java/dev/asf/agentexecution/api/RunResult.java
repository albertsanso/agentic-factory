package dev.asf.agentexecution.api;

public sealed interface RunResult {

    record Succeeded(String summary, String output) implements RunResult {}

    record Failed(String reason) implements RunResult {}

    /** The agent did its job and the work it checked is wrong: {@code findings} says where. */
    record DefectsFound(String summary, String findings) implements RunResult {}
}
