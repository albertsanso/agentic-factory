package dev.asf.execution.core.domain.model;

public record ProgramResult(int exitCode, String stdout, String stderr, boolean truncated, boolean timedOut) {}
