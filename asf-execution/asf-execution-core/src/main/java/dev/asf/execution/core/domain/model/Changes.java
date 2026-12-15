package dev.asf.execution.core.domain.model;

/**
 * All changes to a repository since {@code baseCommit}, as a binary-safe Git patch. As a starting point, with
 * {@code threeWay}, it is applied with a three-way merge that leaves conflicts in the files.
 */
public record Changes(String baseCommit, String patch, boolean threeWay) {

    public Changes(String baseCommit, String patch) {
        this(baseCommit, patch, false);
    }
}
