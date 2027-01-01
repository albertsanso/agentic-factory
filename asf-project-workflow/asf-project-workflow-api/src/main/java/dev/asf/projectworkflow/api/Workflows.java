package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.WorkflowRef;
import java.util.List;
import java.util.Optional;

/** The published workflow definitions, for other contexts. */
public interface Workflows {

    /** The version that intents start with. */
    CompiledWorkflow current();

    /** The version that new work of this kind starts with; empty if that kind has no workflow. */
    Optional<CompiledWorkflow> current(WorkKind kind);

    /** A published version, also one whose file is gone. */
    Optional<CompiledWorkflow> find(WorkflowRef ref);

    /**
     * What keeps a change of this tier that follows this version from being merged without a person, in words; empty if
     * the version fits. A version that was not published never fits.
     */
    default List<String> automaticMerge(WorkflowRef ref, int tier) {
        throw new UnsupportedOperationException();
    }
}
