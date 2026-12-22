package dev.asf.projectworkflow.core.application.findcurrentworkflow;

import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the {@code WorkflowDefinition} that new work of this result starts with, or fails if there is no
 * workflow for it.
 */
public class FindCurrentWorkflowQuery extends DomainQuery {

    private final WorkflowResult result;

    public FindCurrentWorkflowQuery(WorkflowResult result) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.result = result;
    }

    public WorkflowResult result() {
        return result;
    }
}
