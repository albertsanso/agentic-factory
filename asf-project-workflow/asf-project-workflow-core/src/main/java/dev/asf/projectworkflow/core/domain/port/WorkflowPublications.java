package dev.asf.projectworkflow.core.domain.port;

import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import java.util.List;

/** What publishing and retiring store, each in one transaction, with its events. */
public interface WorkflowPublications {

    enum Outcome {
        STORED,
        /** Somebody else published this number. */
        VERSION_TAKEN,
        /** The draft is not the one that was read. */
        DRAFT_CHANGED,
        /** One of the projects changed since it was read. */
        PROJECT_CHANGED
    }

    /**
     * Adds the version and what belongs to it, saves the projects, and removes the draft of {@code draftRevision}; or
     * stores nothing at all.
     */
    Outcome publish(
            WorkflowDefinition definition,
            WorkflowPublication publication,
            int draftRevision,
            List<Project> projects);

    /** Stores who retired the version, when and why, and the projects for which it no longer waits. */
    Outcome retire(WorkflowPublication retired, List<Project> projects);
}
