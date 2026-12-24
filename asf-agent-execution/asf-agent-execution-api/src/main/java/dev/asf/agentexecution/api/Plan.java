package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/**
 * How an agent split the work of a work item into tasks. {@code baseCommit} is the commit that it planned on, which every
 * task starts from. All texts are what an agent wrote.
 */
public record Plan(RunId runId, String baseCommit, String summary, List<Task> tasks) {

    public Plan {
        tasks = List.copyOf(tasks);
    }

    /**
     * {@code dependsOn} holds the IDs of the tasks whose changes this one needs, {@code criteria} those of the acceptance
     * criteria that it serves, and {@code areas} the paths that it expects to touch.
     */
    public record Task(
            String id,
            String title,
            String description,
            List<String> dependsOn,
            List<String> criteria,
            List<String> areas) {

        public Task {
            dependsOn = List.copyOf(dependsOn);
            criteria = List.copyOf(criteria);
            areas = List.copyOf(areas);
        }
    }
}
