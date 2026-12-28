package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.Cost;
import dev.asf.agentexecution.core.domain.model.ModelCall;
import dev.asf.agentexecution.core.domain.model.UsageLine;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface ModelCallRepository {

    /**
     * Stores the call and publishes the events it recorded, in one transaction. Does neither if a call with
     * this ID is stored already.
     */
    void insertIfAbsent(ModelCall call);

    /** Adds up every attempt of every call of the run. */
    Cost costOfRun(RunId runId);

    /** Adds up the calls of all runs of the work item. */
    Cost costOfWorkItem(WorkItemId workItemId);

    /** As {@link #costOfWorkItem} for each of these, in one query. A work item without runs is missing. */
    Map<WorkItemId, Cost> costOfWorkItems(Collection<WorkItemId> workItemIds);

    /** As {@link #costOfWorkItems}, apart for each agent role that had a run, in one query. */
    default Map<WorkItemId, Map<String, Cost>> costByRole(Collection<WorkItemId> workItemIds) {
        throw new UnsupportedOperationException();
    }

    /** Every run of the work item with its calls: oldest run first, then oldest call. */
    List<UsageLine> usage(WorkItemId workItemId);
}
