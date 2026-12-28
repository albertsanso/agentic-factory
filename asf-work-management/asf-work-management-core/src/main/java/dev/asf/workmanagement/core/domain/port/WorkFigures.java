package dev.asf.workmanagement.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.BlockedWork;
import dev.asf.workmanagement.core.ChangeWork;
import dev.asf.workmanagement.core.OpenCount;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Reads many work items at once for figures, without loading the aggregates. {@code projects} that are not there leave
 * nothing out, and an empty set of them everything.
 */
public interface WorkFigures {

    /** Those of these work items that asked for a change. Reviews of pull requests are left out. */
    List<ChangeWork> changes(Collection<WorkItemId> workItemIds, Optional<Set<String>> projects);

    /** Those of these work items that followed any version of the workflow with this name. */
    Set<WorkItemId> following(String workflow, Collection<WorkItemId> workItemIds);

    /** Every work item that has not ended, counted. */
    List<OpenCount> open(Optional<Set<String>> projects);

    List<BlockedWork> blocked(Optional<Set<String>> projects);
}
