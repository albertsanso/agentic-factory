package dev.asf.quality.api;

/** What a verification came to; {@code BROKEN} if a check could not run or its result could not be read. */
public enum Verdict {
    PASSED,
    FAILED,
    BROKEN
}
