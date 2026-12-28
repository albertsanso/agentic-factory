package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;

/**
 * Read-only, for the comparison of a draft of a workflow with what happened. It leaves out no project, so whoever asks
 * shows the answer only to those who see every project.
 */
public interface RecentWork {

    /**
     * The work items that followed any version of the workflow and ended at or after {@code since}, the last to end
     * first and at most {@code limit} of them.
     */
    List<WorkItemId> ended(String workflow, Instant since, int limit);
}
