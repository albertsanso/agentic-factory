package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import java.util.List;

/** What a work item was asked for. */
public enum WorkItemKind {
    /** A change that an intent describes. */
    CHANGE,
    /** The review of a pull request that a person wrote. */
    REVIEW,
    DIAGNOSIS,
    /** The analysis of an incident in production. */
    INCIDENT,
    /** Tests only. */
    TESTS;

    /**
     * The kind of work that is neither a review nor a diagnosis, by the stages of its workflow version: only a workflow
     * for requests for tests checks that nothing but tests changed.
     */
    public static WorkItemKind ofStages(List<Stage> stages) {
        return stages.stream()
                        .anyMatch(stage -> stage.exit() != null
                                && stage.exit().checks().contains(QualityCheck.TEST_ONLY))
                ? TESTS
                : CHANGE;
    }
}
