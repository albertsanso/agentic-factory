package dev.asf.workmanagement.core.domain.port;

import dev.asf.workmanagement.core.PageStart;
import dev.asf.workmanagement.core.WorkItemSummary;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Reads work items for a list, without loading the aggregates. */
public interface WorkItemList {

    /**
     * The newest {@code limit} work items after {@code before} that pass the filter, newest first; those that
     * arrived at the same time by their ID. {@code started} says whether they have had a stage. A {@code repository},
     * {@code stage}, {@code started} or {@code before} of null and
     * empty {@code statuses} leave nothing out, and so do {@code projects} that are not there; an empty set of them
     * leaves out everything.
     */
    List<WorkItemSummary> find(
            Optional<Set<String>> projects,
            String repository,
            String stage,
            Boolean started,
            Set<WorkItemStatus> statuses,
            PageStart before,
            int limit);
}
