package dev.asf.agentexecution.api;

public sealed interface RunResult {

    record Succeeded(String summary, String output) implements RunResult {}

    record Failed(String reason) implements RunResult {}
}
