package dev.asf.governance.api;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.UUID;

/** Used by the orchestrator. */
public interface GateApi {

    /** The tier of the change after this run succeeded. Asking again for the same run gives the same answer. */
    RiskTier assess(WorkItemId workItemId, RunId runId);

    /**
     * Opens the gate {@code gateId}, at which each of {@code roles} must approve the change that the run
     * {@code runId} of {@code stage} left. The run must have been assessed. Repeating it opens none.
     */
    void open(UUID gateId, WorkItemId workItemId, String stage, RunId runId, List<String> roles);

    /** Withdraws the open gate of the work item, if it has one. */
    void withdraw(WorkItemId workItemId);
}
