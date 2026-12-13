package dev.asf.execution.core.model;

public record ProgramResult(int exitCode, String stdout, String stderr, boolean truncated, boolean timedOut) {}
