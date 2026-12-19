package dev.asf.governance.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;

/** Read-only, for the delivery of a change: what governance decided about the change of a work item. */
public interface GateRecords {

    /** Empty if the work item has neither an assessment nor a decision. */
    Optional<GateRecord> find(WorkItemId workItemId);
}
