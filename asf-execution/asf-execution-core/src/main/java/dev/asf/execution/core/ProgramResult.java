package dev.asf.execution.core;

public record ProgramResult(int exitCode, String stdout, String stderr, boolean truncated, boolean timedOut) {}
