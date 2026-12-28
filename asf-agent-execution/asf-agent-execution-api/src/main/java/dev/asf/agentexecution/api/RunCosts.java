package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** What the recorded model calls cost. Calls that are still being reported are not in it. */
public interface RunCosts {

    /** Empty if there is no such run. */
    Optional<RunCost> ofRun(RunId id);

    /** Adds up all runs of the work item. A work item without runs cost nothing. */
    Cost ofWorkItem(WorkItemId id);

    /**
     * As {@link #ofWorkItem} for each of these work items, in one lookup. One without runs is missing in the
     * answer, which tells it from one whose runs cost nothing yet.
     */
    Map<WorkItemId, Cost> ofWorkItems(Collection<WorkItemId> ids);

    /**
     * As {@link #ofWorkItems}, apart for each agent role that had a run of the work item. Trials and replays belong to
     * no work item and are not in it.
     */
    default Map<WorkItemId, Map<String, Cost>> byRole(Collection<WorkItemId> ids) {
        throw new UnsupportedOperationException();
    }

    /** {@code costUsd} adds up the known costs; {@code complete} is false if a model had no price. */
    record Cost(BigDecimal costUsd, boolean complete) {}

    /**
     * The cost of a run over all its attempts, and that of its work item. For a replay the work item is its own ID, and
     * {@code repeats} is the run that it repeats; null for any other run.
     */
    record RunCost(WorkItemId workItemId, Cost run, Cost workItem, RunId repeats) {

        public RunCost(WorkItemId workItemId, Cost run, Cost workItem) {
            this(workItemId, run, workItem, null);
        }
    }
}
