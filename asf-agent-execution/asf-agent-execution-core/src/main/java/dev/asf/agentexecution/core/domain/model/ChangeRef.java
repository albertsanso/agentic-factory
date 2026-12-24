package dev.asf.agentexecution.core.domain.model;

/**
 * Names a change set without holding it: its base commit, the SHA-256 of its stored content and whether it applies
 * with a three-way merge. With {@code merge}, another change is merged into it. The content is fetched from the knowledge store.
 */
public record ChangeRef(String baseCommit, String sha256, boolean threeWay, boolean merge) {

    public ChangeRef(String baseCommit, String sha256, boolean threeWay) {
        this(baseCommit, sha256, threeWay, false);
    }
}
