package dev.asf.projectworkflow.core.domain.port;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.List;
import java.util.Optional;

/** The published versions. There is no way to change or remove one. */
public interface WorkflowDefinitionRepository {

    Optional<WorkflowDefinition> find(WorkflowRef ref);

    /** The versions of the workflow with this name, in no order. */
    List<String> versions(String name);

    /** Stores all of them or none, and fails if one of the versions is already stored. */
    void add(List<WorkflowDefinition> definitions);
}
