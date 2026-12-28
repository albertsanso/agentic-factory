package dev.asf.projectworkflow.core.domain.port;

import dev.asf.projectworkflow.core.WorkflowDescription;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;

/** A definition as the text of a definition file. */
public interface WorkflowText {

    /** {@code description} can be null. */
    String write(WorkflowDefinition definition, WorkflowDescription description);
}
