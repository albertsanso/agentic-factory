package dev.asf.execution.core.domain.model;

import dev.asf.platform.kernel.Patch;

/**
 * All changes to a repository since {@code baseCommit}, as a binary-safe Git patch. As a starting point, with
 * {@code threeWay}, it is applied with a three-way merge that leaves conflicts in the files.
 */
public record Changes(String baseCommit, Patch patch, boolean threeWay) {

    public Changes(String baseCommit, Patch patch) {
        this(baseCommit, patch, false);
    }
}
