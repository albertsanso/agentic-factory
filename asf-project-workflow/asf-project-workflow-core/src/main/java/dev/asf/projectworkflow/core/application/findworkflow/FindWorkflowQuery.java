package dev.asf.projectworkflow.core.application.findworkflow;

import dev.asf.platform.kernel.WorkflowRef;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the published {@code WorkflowDefinition}, or fails if the version was never published. */
public class FindWorkflowQuery extends DomainQuery {

    private final WorkflowRef ref;

    public FindWorkflowQuery(WorkflowRef ref) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.ref = ref;
    }

    public WorkflowRef ref() {
        return ref;
    }
}
