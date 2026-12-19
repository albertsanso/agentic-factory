package dev.asf.workmanagement.core.domain.port;

import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.util.Map;

public interface WorkItemCounts {

    /** How many work items have each status; a status that none has may be missing. */
    Map<WorkItemStatus, Long> byStatus();
}
