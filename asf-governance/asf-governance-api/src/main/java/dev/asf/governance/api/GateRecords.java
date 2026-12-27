package dev.asf.governance.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/** Read-only, for the delivery of a change and for figures: what people decided about the change of a work item. */
public interface GateRecords {

    /** Empty if the work item has neither an assessment nor a decision. */
    Optional<GateRecord> find(WorkItemId workItemId);

    /** The gate of the work item that waits for a decision, or empty. */
    default Optional<OpenGate> openGate(WorkItemId workItemId) {
        throw new UnsupportedOperationException();
    }

    /** {@code aboutChange} is false for a gate about a specification; {@code changeDigest} is that of what waits. */
    record OpenGate(boolean aboutChange, String changeDigest) {}

    /**
     * Those of the work items for which people requested changes at a gate about the change, in one lookup, whatever
     * was decided afterwards. A specification that its requester returned does not count.
     */
    default Set<WorkItemId> returned(Collection<WorkItemId> workItemIds) {
        throw new UnsupportedOperationException();
    }
}
