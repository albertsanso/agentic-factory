package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.WorkflowRef;
import java.util.Optional;

/** The published workflow definitions, for other contexts. */
public interface Workflows {

    /** The version that intents start with. */
    CompiledWorkflow current();

    /** The version that reviews of pull requests start with; empty if reviews are not available. */
    Optional<CompiledWorkflow> currentReview();

    /** A published version, also one whose file is gone. */
    Optional<CompiledWorkflow> find(WorkflowRef ref);
}
