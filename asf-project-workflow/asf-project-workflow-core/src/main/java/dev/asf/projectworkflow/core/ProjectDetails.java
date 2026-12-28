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
 * setup warns of, {@code newerWorkflow} a higher version of its workflow, or null, and {@code waiting} the version
 * that waits for the end of an iteration, or null.
 */
public record ProjectDetails(
        ProjectKey key,
        ProjectSettings settings,
        int revision,
        SortedMap<String, RiskTier> required,
        WorkflowRef newerWorkflow,
        List<ProjectProblem> lacks,
        List<ProjectProblem> warnings,
        Waiting waiting) {

    /** {@code reasons} are what keeps the project from taking it on, apart from an iteration. */
    public record Waiting(WorkflowRef workflow, String publishedBy, List<String> reasons) {

        public Waiting {
            reasons = List.copyOf(reasons);
        }
    }

    public ProjectDetails {
        lacks = List.copyOf(lacks);
        warnings = List.copyOf(warnings);
    }
}
