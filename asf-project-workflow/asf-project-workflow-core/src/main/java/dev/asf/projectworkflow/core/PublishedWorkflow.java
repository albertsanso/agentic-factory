package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.WorkflowRef;
import java.util.List;

/** The version that was published, and each project that moved to it or waits for the end of its iteration. */
public record PublishedWorkflow(WorkflowRef ref, List<Moved> projects) {

    public record Moved(String project, boolean waits) {}

    public PublishedWorkflow {
        projects = List.copyOf(projects);
    }
}
