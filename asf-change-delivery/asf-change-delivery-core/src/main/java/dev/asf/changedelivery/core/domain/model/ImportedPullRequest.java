package dev.asf.changedelivery.core.domain.model;

/**
 * The pull request as it was imported: the commit that is reviewed, the commit where it parted from its base
 * branch, and what its author wrote about it.
 */
public record ImportedPullRequest(String head, String mergeBase, String title, String description, String author) {}
