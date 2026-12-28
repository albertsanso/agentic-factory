package dev.asf.governance.api;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Read-only, for the comparison of a draft of a workflow with what happened. */
public interface RecordedRisks {

    /**
     * What the latest assessment of each of these work items recorded, in one lookup. One without any, or with one from
     * before policies had versions, is missing.
     */
    Map<WorkItemId, Recorded> of(Collection<WorkItemId> workItemIds);

    /** The tier, and the approver roles that the policy and the project required at it. */
    record Recorded(RiskTier tier, List<String> requiredRoles) {

        public Recorded {
            requiredRoles = List.copyOf(requiredRoles);
        }
    }
}
