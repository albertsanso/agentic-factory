package dev.asf.operations.core.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A deployment to production before an incident, with the work and the commits that it brought. */
public record RecentChange(
        String commit, String previousCommit, Instant deployedAt, List<UUID> workItems, List<Commit> commits) {

    public RecentChange {
        workItems = List.copyOf(workItems);
        commits = List.copyOf(commits);
    }

    public record Commit(String sha, String subject) {}
}
