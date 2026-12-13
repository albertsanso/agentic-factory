package dev.asf.execution.api;

public record CommandResult(int exitCode, String stdout, String stderr, boolean truncated, boolean timedOut) {}
