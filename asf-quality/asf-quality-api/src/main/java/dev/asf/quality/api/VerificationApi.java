package dev.asf.quality.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/** Used by the orchestrator. The result arrives as a {@link StageVerified} event. */
public interface VerificationApi {

    /** Queues the verification of the stage that {@code runId} succeeded in. Repeating an ID has no effect. */
    void request(UUID verificationId, WorkItemId workItemId, RunId runId, String stage, Criteria criteria);

    /** Withdraws every verification of the work item that has no result yet; none of them publishes one. */
    void withdraw(WorkItemId workItemId);
}
