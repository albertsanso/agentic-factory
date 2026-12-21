package dev.asf.execution.api;

import dev.asf.platform.kernel.Patch;

/**
 * All changes to a repository since {@code baseCommit}, as a binary-safe Git patch. As a starting point, with
 * {@code threeWay}, the patch may conflict with {@code baseCommit}: the sandbox merges it and leaves the conflicts in
 * the files as markers.
 */
public record ChangeSet(String baseCommit, Patch patch, boolean threeWay) {

    public ChangeSet(String baseCommit, Patch patch) {
        this(baseCommit, patch, false);
    }
}
