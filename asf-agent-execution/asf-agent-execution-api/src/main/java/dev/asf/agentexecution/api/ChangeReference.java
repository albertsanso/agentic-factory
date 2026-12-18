package dev.asf.agentexecution.api;

/**
 * Names the change set that a run starts from without holding it: the commit it applies to, the SHA-256 of its
 * stored content, and whether it applies with a three-way merge ({@link CodeChange}). The content is fetched with
 * {@link RunAccess#startingChange}.
 */
public record ChangeReference(String baseCommit, String sha256, Boolean threeWay) {

    public ChangeReference {
        threeWay = Boolean.TRUE.equals(threeWay);
    }
}
