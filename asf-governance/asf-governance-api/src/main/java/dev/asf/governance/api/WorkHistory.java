package dev.asf.governance.api;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Read-only, for figures about work: when something happened to a work item, which it does not store itself. The
 * answers come from the audit journal, so they reach back as far as that does.
 */
public interface WorkHistory {

    /** The work items that ended at or after {@code from} and before {@code until}, the first to end first. */
    List<EndedWork> ended(Instant from, Instant until);

    /**
     * How and when each of these work items ended, in one lookup. One that has not, or that did before the journal
     * existed, is missing.
     */
    List<EndedWork> ended(Collection<WorkItemId> workItemIds);

    /**
     * How many rework rounds each of these work items had, whatever caused them, in one lookup. One without any, or from
     * before the journal existed, is missing. A retry by a person does not start the count again.
     */
    Map<WorkItemId, Integer> reworkRounds(Collection<WorkItemId> workItemIds);

    /**
     * When each of these work items was blocked the last time, in one lookup. One that never was, or that was before
     * the journal existed, is missing.
     */
    Map<WorkItemId, Instant> lastBlocked(Collection<WorkItemId> workItemIds);

    /** {@code done} is false for work that was cancelled. */
    record EndedWork(WorkItemId workItemId, Instant at, boolean done) {}
}
