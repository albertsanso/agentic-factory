package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.Patch;

/** All changes a work item has made to its repository so far, as a Git patch against {@code baseCommit}; with {@code threeWay}, one to apply with a three-way merge. */
public record RunChanges(String baseCommit, Patch patch, boolean threeWay) {

    public RunChanges(String baseCommit, Patch patch) {
        this(baseCommit, patch, false);
    }
}
