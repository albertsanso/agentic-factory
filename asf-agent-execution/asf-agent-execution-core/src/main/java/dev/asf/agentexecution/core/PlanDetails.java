package dev.asf.agentexecution.core;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/** The plan that the run {@code runId} wrote on the commit {@code baseCommit}. */
public record PlanDetails(RunId runId, String baseCommit, Content content) {

    public record Content(String summary, List<Task> tasks) {

        public Content {
            tasks = List.copyOf(tasks);
        }
    }

    /** {@code dependsOn} holds IDs of tasks, {@code criteria} those of acceptance criteria, {@code areas} paths. */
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
