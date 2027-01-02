package dev.asf.changedelivery.core;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;

/** A deployment to production with the work and the commits that it brought, where they can be told. */
public record DeployedChange(
        String commit, String previousCommit, Instant deployedAt, List<WorkItemId> workItems, List<Commit> commits) {

    public DeployedChange {
        workItems = List.copyOf(workItems);
        commits = List.copyOf(commits);
    }

    public record Commit(String sha, String subject) {}
}
