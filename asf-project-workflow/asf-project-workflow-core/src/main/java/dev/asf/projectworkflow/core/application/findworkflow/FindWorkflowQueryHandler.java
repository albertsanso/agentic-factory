package dev.asf.projectworkflow.core.application.findworkflow;

import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkflowQueryHandler extends DomainQueryHandler<FindWorkflowQuery, WorkflowDefinition> {

    private final WorkflowDefinitionRepository repository;

    public FindWorkflowQueryHandler(WorkflowDefinitionRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainQueryResponse<WorkflowDefinition> handle(FindWorkflowQuery query) {
        return repository
                .find(query.ref())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
