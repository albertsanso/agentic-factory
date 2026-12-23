package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.WorkflowRef;
import java.util.Optional;

/** The published workflow definitions, for other contexts. */
public interface Workflows {

    /** The version that intents start with. */
    CompiledWorkflow current();

    /** The version that new work of this kind starts with; empty if that kind has no workflow. */
    Optional<CompiledWorkflow> current(WorkKind kind);

    /** A published version, also one whose file is gone. */
    Optional<CompiledWorkflow> find(WorkflowRef ref);
}
