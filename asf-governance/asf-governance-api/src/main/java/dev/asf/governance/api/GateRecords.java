package dev.asf.governance.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/** Read-only, for the delivery of a change and for figures: what people decided about the change of a work item. */
public interface GateRecords {

    /** Empty if the work item has neither an assessment nor a decision. */
    Optional<GateRecord> find(WorkItemId workItemId);

    /**
     * Those of the work items for which people requested changes at a gate about the change, in one lookup, whatever
     * was decided afterwards. A specification that its requester returned does not count.
     */
    default Set<WorkItemId> returned(Collection<WorkItemId> workItemIds) {
        throw new UnsupportedOperationException();
    }
}
