package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import java.util.List;

/**
 * One published version. {@code publication} is null for one from a file. {@code refusal} says why no project can choose
 * it, and is null if one can. {@code projects} are the keys of those that follow it, and {@code waiting} of those that
 * get it once their iteration is closed.
 */
public record WorkflowVersionDetails(
        WorkflowDefinition definition,
        String text,
        WorkflowDescription description,
        WorkflowPublication publication,
        String refusal,
        List<String> projects,
        List<String> waiting) {

    public WorkflowRef ref() {
        return definition.ref();
    }

    public WorkflowVersionDetails {
        projects = List.copyOf(projects);
        waiting = List.copyOf(waiting);
    }
}
