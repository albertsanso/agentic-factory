package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.Patch;

/**
 * What the branch of a pull request holds: the change of {@code head} against {@code baseCommit}, commits of people
 * included. {@code delivered} as in {@link BranchHead}.
 */
public record BranchChange(String head, boolean delivered, String baseCommit, Patch patch) {}
