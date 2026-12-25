package dev.asf.quality.core;

import java.time.Instant;

/**
 * The latest complete evaluation of a version, over all its suites. Without one {@code at} is null and the numbers are 0.
 */
public record Score(boolean hasSuite, int passed, int graded, Instant at) {}
