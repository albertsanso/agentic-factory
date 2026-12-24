package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.ProjectSettings;
import java.util.List;
import java.util.Optional;

/** What {@link ProjectChecks} say. {@code warnings} keep nobody from saving, and there are settings if no problem does. */
public record ProjectFindings(
        List<ProjectProblem> problems, List<ProjectProblem> warnings, Optional<ProjectSettings> settings) {

    public ProjectFindings {
        problems = List.copyOf(problems);
        warnings = List.copyOf(warnings);
    }
}
