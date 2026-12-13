package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;

/** Used by the orchestrator to request runs. Agent workers use {@link RunQueue}. */
public interface RunApi {

    /** Queues a run. Requesting the same run ID again has no effect. */
    void request(RunId runId, AgentTask task);

    /** Cancels every run of the work item that has not ended. Repeating it has no effect. */
    void cancel(WorkItemId workItemId);

    /** The changes after the last finished stage that had any, or empty. */
    Optional<CodeChange> changes(WorkItemId workItemId);
}
