package dev.asf.projectworkflow.core.domain.model;

import dev.asf.platform.kernel.WorkflowRef;
import java.util.Objects;

/** The version that a project gets once no iteration holds it, and the person who published it. */
public record NextWorkflow(WorkflowRef ref, String by) {

    public NextWorkflow {
        Objects.requireNonNull(ref, "ref must not be null");
        Objects.requireNonNull(by, "by must not be null");
    }
}
