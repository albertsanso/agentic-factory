package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.WorkItemId;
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

    /** Empty before delivery was requested. */
    Optional<PullRequestView> find(WorkItemId workItemId);
}
