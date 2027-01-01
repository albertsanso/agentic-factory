package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

/**
 * The pull request of the work item was merged. {@code automatic} says that the factory did it, and {@code grounds}
 * what that rested on. Both are null in events from before, which people merged.
 */
public record PullRequestMerged(
        WorkItemId workItemId, String mergeCommit, String mergedBy, Boolean automatic, Grounds grounds)
        implements DomainEvent {

    public PullRequestMerged(WorkItemId workItemId, String mergeCommit, String mergedBy) {
        this(workItemId, mergeCommit, mergedBy, null, null);
    }

    public boolean byTheFactory() {
        return Boolean.TRUE.equals(automatic);
    }

    /** The head that was merged, its tier by the policy version, and the named checks that had passed. */
    public record Grounds(String head, int tier, String policyVersion, List<String> checks) {

        public Grounds {
            checks = checks == null ? List.of() : List.copyOf(checks);
        }
    }
}
