package dev.asf.agentexecution.core.domain.model;

/** All changes a work item has made to its repository so far, as a Git patch against {@code baseCommit}; with {@code threeWay}, one to apply with a three-way merge. */
public record RunChanges(String baseCommit, String patch, boolean threeWay) {

    public RunChanges(String baseCommit, String patch) {
        this(baseCommit, patch, false);
    }
}
