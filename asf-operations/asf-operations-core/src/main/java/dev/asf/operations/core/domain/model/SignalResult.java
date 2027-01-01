package dev.asf.operations.core.domain.model;

/**
 * What one signal showed: {@code before} and {@code after} are null where there were too few samples, and then
 * {@code state} is {@code UNKNOWN}. Otherwise it is {@code PASSED} or {@code REGRESSED}.
 */
public record SignalResult(String name, Double before, Double after, CheckState state) {}
