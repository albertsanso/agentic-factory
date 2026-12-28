package dev.asf.projectworkflow.core.application.findworkflowversion;

import dev.asf.platform.kernel.WorkflowRef;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code WorkflowVersionDetails}, or fails if nobody published the version. */
public class FindWorkflowVersionQuery extends DomainQuery {

    private final WorkflowRef version;

    public FindWorkflowVersionQuery(WorkflowRef version) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.version = version;
    }

    public WorkflowRef version() {
        return version;
    }
}
