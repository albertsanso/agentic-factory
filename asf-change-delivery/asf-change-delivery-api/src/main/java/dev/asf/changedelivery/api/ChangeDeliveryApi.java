package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;

/** Used by the orchestrator. */
public interface ChangeDeliveryApi {

    /** Whether work on {@code repository} ends with a pull request. Repositories without one end with the patch. */
    boolean delivers(String repository);

    /**
     * The work item was cancelled. Closes its pull request and deletes its branch, if it has any. Repeating it
     * has no further effect.
     */
    void withdraw(WorkItemId workItemId);

    /**
     * The logins of those who authored or committed the commits that people pushed to the branch of the work item,
     * and the names of those that the platform could not link to an account. Empty if only the factory wrote it.
     */
    List<String> authors(WorkItemId workItemId);

    /**
     * The work item that a commit belongs to: its pull request was merged with it, or the factory pushed it for it.
     * Takes the full SHA. Empty for any other commit, also one that people pushed to the branch.
     */
    Optional<WorkItemId> findByCommit(String commit);

    /** Empty before delivery was requested. */
    Optional<PullRequestView> find(WorkItemId workItemId);
}
