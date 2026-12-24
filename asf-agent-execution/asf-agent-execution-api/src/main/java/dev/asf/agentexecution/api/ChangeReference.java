package dev.asf.agentexecution.api;

/**
 * Names the change set that a run starts from without holding it: the commit it applies to, the SHA-256 of its
 * stored content, and whether it applies with a three-way merge ({@link CodeChange}). The content is fetched with
 * {@link RunAccess#startingChange}. With {@code merge}, another change is merged into it when the sandbox is created
 * ({@link RunAccess#startingMerge}), and leaves the conflict that the run resolves.
 */
public record ChangeReference(String baseCommit, String sha256, Boolean threeWay, Boolean merge) {

    public ChangeReference {
        threeWay = Boolean.TRUE.equals(threeWay);
        merge = Boolean.TRUE.equals(merge);
    }

    public ChangeReference(String baseCommit, String sha256, Boolean threeWay) {
        this(baseCommit, sha256, threeWay, false);
    }
}
