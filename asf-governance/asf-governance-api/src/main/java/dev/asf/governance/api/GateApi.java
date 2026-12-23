package dev.asf.governance.api;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Used by the orchestrator. */
public interface GateApi {

    /** The tier of a change, and the roles that must approve it at least, whatever the workflow says. */
    record Assessment(RiskTier tier, List<String> requiredRoles) {

        public Assessment {
            Objects.requireNonNull(tier, "tier must not be null");
            requiredRoles = List.copyOf(requiredRoles);
        }
    }

    /**
     * What the policy says about the change after this run succeeded. Asking again for the same run gives the same
     * answer. It fails if no decision can be obtained, and then the change must not go on.
     */
    Assessment assess(WorkItemId workItemId, RunId runId);

    /**
     * Opens the gate {@code gateId}, at which each of {@code roles} must approve the change that the run
     * {@code runId} of {@code stage} left. The run must have been assessed. Repeating it opens none.
     */
    void open(UUID gateId, WorkItemId workItemId, String stage, RunId runId, List<String> roles);

    /** Withdraws the open gate of the work item, if it has one. */
    void withdraw(WorkItemId workItemId);
}
