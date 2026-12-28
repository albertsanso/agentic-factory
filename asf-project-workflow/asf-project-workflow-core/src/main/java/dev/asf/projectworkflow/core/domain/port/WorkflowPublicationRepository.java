package dev.asf.projectworkflow.core.domain.port;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import java.util.List;
import java.util.Optional;

/** The versions that were published in the portal. */
public interface WorkflowPublicationRepository {

    Optional<WorkflowPublication> find(WorkflowRef ref);

    /** By name and version. */
    List<WorkflowPublication> all();
}
