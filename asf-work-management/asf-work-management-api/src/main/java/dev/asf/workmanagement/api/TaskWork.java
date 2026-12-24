package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.UUID;

/**
 * What must be requested for the tasks of a work item: every run that has not ended, and the one merge that is wanted now,
 * or null. It also holds what was requested before, so that a request that was lost is made again: requesting it twice
 * has no effect.
 */
public record TaskWork(List<Run> runs, Merge merge) {

    public TaskWork {
        runs = List.copyOf(runs);
    }

    /**
     * {@code resolves} is the merge whose conflict in {@code files} the run resolves, or null for a run that does the
     * task itself.
     */
    public record Run(String task, RunId runId, UUID resolves, List<String> files) {

        public Run {
            files = List.copyOf(files);
        }
    }

    /** The changes of the run {@code runId} are to become part of the change of the work item. */
    public record Merge(UUID mergeId, String task, RunId runId) {}
}
