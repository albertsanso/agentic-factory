package dev.asf.agentexecution.core.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * The state that every attempt of a run of a task starts from, whatever is merged meanwhile. {@code changeSet} is the
 * artifact with the changes since {@code baseCommit}, or null for the commit alone, and {@code sha256} the hash of its
 * content. {@code merge} is the merge whose conflict the run resolves, or null: then the sandbox holds that conflict.
 * {@code threeWay} marks an imported change that a sandbox applies with a three-way merge.
 */
public record RunStart(String baseCommit, UUID changeSet, String sha256, UUID merge, boolean threeWay) {

    /** A change that a sandbox applies as it is. */
    public RunStart(String baseCommit, UUID changeSet, String sha256, UUID merge) {
        this(baseCommit, changeSet, sha256, merge, false);
    }

    public RunStart {
        Objects.requireNonNull(baseCommit, "baseCommit must not be null");
        if ((changeSet == null) != (sha256 == null)) {
            throw new IllegalArgumentException("A change set and its hash belong together");
        }
    }
}
