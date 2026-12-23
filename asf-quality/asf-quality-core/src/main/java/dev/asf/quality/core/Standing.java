package dev.asf.quality.core;

/**
 * How a version stands on the current suites of its role. {@code hasSuite} is false for a role without one, and then
 * nothing else is set. {@code evaluated} says whether it has a complete evaluation, {@code passed} whether it passed
 * against the released version, and {@code reason} why not.
 */
public record Standing(boolean hasSuite, boolean evaluated, boolean passed, String reason) {}
