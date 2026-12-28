package dev.asf.projectworkflow.core.domain.port;

import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import java.util.List;
import java.util.Optional;

public interface WorkflowDraftRepository {

    Optional<WorkflowDraft> find(String name);

    /** By name. */
    List<WorkflowDraft> all();

    /**
     * Stores the draft in place of the one with the revision before its own, or as a new one if its revision is 1.
     * False, and nothing is stored, if the stored draft has another revision.
     */
    boolean save(WorkflowDraft draft);

    void delete(String name);
}
