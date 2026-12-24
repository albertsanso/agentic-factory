package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.ProjectSettings;
import java.util.List;
import java.util.SortedMap;

/**
 * A project as people read it. {@code required} has each approver role that a change can need, whoever asks for it,
 * with its lowest tier; {@code lacks} is what keeps some work from being approved by now, {@code warnings} what the
 * setup warns of, and {@code newerWorkflow} a higher version of its workflow, or null.
 */
public record ProjectDetails(
        ProjectKey key,
        ProjectSettings settings,
        int revision,
        SortedMap<String, RiskTier> required,
        WorkflowRef newerWorkflow,
        List<ProjectProblem> lacks,
        List<ProjectProblem> warnings) {

    public ProjectDetails {
        lacks = List.copyOf(lacks);
        warnings = List.copyOf(warnings);
    }
}
