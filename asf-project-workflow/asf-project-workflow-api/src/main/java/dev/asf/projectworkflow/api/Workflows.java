package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.WorkflowRef;
import java.util.Optional;

/** The published workflow definitions, for other contexts. */
public interface Workflows {

    /** The version that new work starts with. */
    CompiledWorkflow current();

    /** A published version, also one whose file is gone. */
    Optional<CompiledWorkflow> find(WorkflowRef ref);
}
