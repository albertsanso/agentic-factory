package dev.asf.projectworkflow.core.domain.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * What work that follows a definition ends with: a change of the factory, the review of a pull request or the
 * diagnosis of a failed build or the analysis of an incident.
 */
public enum WorkflowResult {
    CHANGE,
    REVIEW,
    DIAGNOSIS,
    INCIDENT;

    /** The word that names it in a definition file. */
    public String text() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<WorkflowResult> of(String text) {
        return Arrays.stream(values()).filter(result -> result.text().equals(text)).findFirst();
    }
}
