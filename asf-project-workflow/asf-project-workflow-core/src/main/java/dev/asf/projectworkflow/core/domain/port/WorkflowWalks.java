package dev.asf.projectworkflow.core.domain.port;

import dev.asf.projectworkflow.core.domain.model.Demands;
import dev.asf.projectworkflow.core.domain.model.Walk;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;

/** Every way through a definition that results in a change. The runtime has the orchestrator find them. */
public interface WorkflowWalks {

    Walk walk(WorkflowDefinition definition, Demands demands);
}
