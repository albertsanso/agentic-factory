package dev.asf.projectworkflow.core.application.findworkflowversion;

import dev.asf.projectworkflow.core.WorkflowVersionDetails;
import dev.asf.projectworkflow.core.WorkflowVersionReader;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkflowVersionQueryHandler
        extends DomainQueryHandler<FindWorkflowVersionQuery, WorkflowVersionDetails> {

    private final WorkflowVersionReader reader;

    public FindWorkflowVersionQueryHandler(WorkflowVersionReader reader) {
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<WorkflowVersionDetails> handle(FindWorkflowVersionQuery query) {
        return reader.find(query.version())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
