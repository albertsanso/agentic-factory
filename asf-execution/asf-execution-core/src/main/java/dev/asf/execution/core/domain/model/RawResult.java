package dev.asf.execution.core.domain.model;

/**
 * How a program exited, with its output byte for byte. {@code truncated} says that {@code stdout} is not all of it, which
 * makes it useless: nothing marks the gap.
 */
public record RawResult(int exitCode, byte[] stdout, String stderr, boolean truncated) {}
