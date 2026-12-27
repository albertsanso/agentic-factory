package dev.asf.changedelivery.core;

import dev.asf.platform.kernel.Patch;

/** What a branch holds: the change of {@code head} against {@code baseCommit}. */
public record BranchChange(String head, boolean delivered, String baseCommit, Patch patch) {}
