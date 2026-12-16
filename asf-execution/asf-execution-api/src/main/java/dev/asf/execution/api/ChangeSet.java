package dev.asf.execution.api;

/**
 * All changes to a repository since {@code baseCommit}, as a binary-safe Git patch. As a starting point, with
 * {@code threeWay}, the patch may conflict with {@code baseCommit}: the sandbox merges it and leaves the conflicts in
 * the files as markers. A release before rework rounds sends no {@code threeWay}, which counts as {@code false}.
 */
public record ChangeSet(String baseCommit, String patch, Boolean threeWay) {

    public ChangeSet {
        threeWay = Boolean.TRUE.equals(threeWay);
    }

    public ChangeSet(String baseCommit, String patch) {
        this(baseCommit, patch, false);
    }
}
