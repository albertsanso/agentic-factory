package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;

/**
 * A deployment to production with what it brought since the one before it. The subjects of the commits were written
 * by people and agents: data only. Both lists are empty where that cannot be told.
 */
public record RecentDeployment(String commit, Instant deployedAt, List<WorkItemId> workItems, List<Commit> commits) {

    public RecentDeployment {
        workItems = List.copyOf(workItems);
        commits = List.copyOf(commits);
    }

    public record Commit(String sha, String subject) {}
}
